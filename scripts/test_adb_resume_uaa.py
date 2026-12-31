#!/usr/bin/env python3
"""Unit tests for pure parsing/helper functions in adb_resume_uaa.py."""

from __future__ import annotations

import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import adb_resume_uaa as uaa  # noqa: E402


SAMPLE_DUMPSYS_SERVICES_RUNNING = """
  * ServiceRecord{78f84dc u0 com.steve1316.uma_android_automation/com.steve1316.automation_library.utils.BotService}
    app=ProcessRecord{5a5a1fd 23031:com.steve1316.uma_android_automation/u0a85}
    createTime=-1m26s483ms startingBgTimeout=--
  * ServiceRecord{f705d16 u0 com.steve1316.uma_android_automation/com.steve1316.automation_library.utils.MediaProjectionService}
    app=ProcessRecord{5a5a1fd 23031:com.steve1316.uma_android_automation/u0a85}
    isForeground=true foregroundId=1 foregroundNoti=Notification(channel=STATUS_QUIET)
    createTime=-1m26s818ms startingBgTimeout=--
  * ServiceRecord{d1bfe59 u0 com.steve1316.uma_android_automation/com.steve1316.automation_library.utils.MyAccessibilityService}
    app=ProcessRecord{5a5a1fd 23031:com.steve1316.uma_android_automation/u0a85}
    createTime=-14s386ms startingBgTimeout=--
"""

SAMPLE_DUMPSYS_WINDOWS = """
  Window #4 Window{bd8cba8 u0 StatusBar}:
    mOwnerUid=10039 package=com.android.systemui
    mAttrs={(0,0)(1080x63) ty=STATUS_BAR}
    Frames: parent=[0,0][1080,1920] display=[0,0][1080,1920] frame=[0,0][1080,63]
  Window #5 Window{54db556 u0 com.steve1316.uma_android_automation}:
    mOwnerUid=10085 showForAllUsers=false package=com.steve1316.uma_android_automation appop=SYSTEM_ALERT_WINDOW
    mAttrs={(539,-24)(wrapxwrap) gr=TOP START CENTER sim={adjust=pan} ty=APPLICATION_OVERLAY fmt=TRANSLUCENT wanim=0x1030004
      fl=NOT_FOCUSABLE NOT_TOUCH_MODAL HARDWARE_ACCELERATED
      pfl=USE_BLAST INSET_PARENT_FRAME_BY_IME}
    Requested w=63 h=63 mLayoutSeq=1779
    Frames: parent=[0,0][1080,1920] display=[0,0][1080,1920] frame=[539,0][602,63] last=[539,0][602,63] insetsChanged=false
  Window #6 Window{32ba70b u0 com.steve1316.uma_android_automation}:
    mOwnerUid=10085 showForAllUsers=false package=com.steve1316.uma_android_automation appop=SYSTEM_ALERT_WINDOW
    mAttrs={(459,1660)(162x162) gr=TOP START CENTER ty=APPLICATION_OVERLAY alpha=0.0
      fl=NOT_FOCUSABLE NOT_TOUCHABLE HARDWARE_ACCELERATED}
    Frames: frame=[459,1660][621,1822]
  Window #7 Window{9530891 u0 com.steve1316.uma_android_automation}:
    mOwnerUid=10085 showForAllUsers=false package=com.steve1316.uma_android_automation appop=SYSTEM_ALERT_WINDOW
    mAttrs={(0,0)(wrapxwrap) gr=CENTER ty=APPLICATION_OVERLAY alpha=0.0
      fl=NOT_FOCUSABLE NOT_TOUCHABLE LAYOUT_IN_SCREEN LAYOUT_NO_LIMITS HARDWARE_ACCELERATED}
    Frames: frame=[232,940][848,981]
"""

SAMPLE_UAA_HOME_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node class="android.widget.FrameLayout" bounds="[0,0][1080,1920]">
    <node class="android.view.ViewGroup" clickable="false" bounds="[40,160][1040,260]">
      <node class="android.widget.TextView" text="Career" clickable="true" bounds="[60,180][200,240]" />
      <node class="android.widget.TextView" text="Dailies" clickable="true" bounds="[210,180][350,240]" />
    </node>
    <node class="android.view.ViewGroup" clickable="true" bounds="[640,300][960,390]">
      <node class="android.widget.TextView" text="Grandmasters" clickable="false" bounds="[660,315][940,375]" />
    </node>
  </node>
</hierarchy>
"""

SAMPLE_UAA_DAILIES_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node class="android.widget.FrameLayout" bounds="[0,0][1080,1920]">
    <node class="android.view.ViewGroup" clickable="false" bounds="[40,160][400,260]">
      <node class="android.widget.TextView" text="Career" clickable="true" bounds="[60,180][200,240]" />
      <node class="android.widget.TextView" text="Dailies" clickable="true" bounds="[210,180][350,240]" />
    </node>
    <node class="android.view.ViewGroup" clickable="true" bounds="[640,300][980,390]">
      <node class="android.widget.TextView" text="Dailies" clickable="false" bounds="[660,315][960,375]" />
    </node>
  </node>
</hierarchy>
"""

SAMPLE_MP_DIALOG_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node class="android.widget.FrameLayout" package="com.android.systemui" bounds="[80,700][1000,1200]">
    <node text="Start recording or casting with Uma Android Automation?" bounds="[120,760][960,880]" />
    <node text="Cancel" resource-id="android:id/button2" clickable="true" bounds="[500,1080][700,1160]" />
    <node text="Start now" resource-id="android:id/button1" clickable="true" bounds="[720,1080][960,1160]" />
  </node>
</hierarchy>
"""

SAMPLE_MP_ANDROID14_SPINNER_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node class="android.widget.FrameLayout" package="com.android.systemui" bounds="[80,700][1000,1200]">
    <node text="A single app" clickable="true" bounds="[140,860][940,950]" />
    <node text="Start" resource-id="android:id/button1" clickable="true" bounds="[720,1080][960,1160]" />
  </node>
</hierarchy>
"""

SAMPLE_MP_ANDROID14_MENU_XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node class="android.widget.ListView" package="com.android.systemui" bounds="[140,860][940,1060]">
    <node text="A single app" clickable="true" bounds="[140,860][940,950]" />
    <node text="Entire screen" clickable="true" bounds="[140,950][940,1040]" />
  </node>
</hierarchy>
"""


class TestAdbResumeUaa(unittest.TestCase):
    def test_parse_bounds_center(self) -> None:
        self.assertEqual(uaa.parse_bounds_center("[539,0][602,63]"), (570, 31))
        self.assertEqual(uaa.parse_bounds_center("[100,200][300,400]"), (200, 300))
        self.assertIsNone(uaa.parse_bounds_center(""))
        self.assertIsNone(uaa.parse_bounds_center("[300,200][100,400]"))

    def test_parse_service_state_running(self) -> None:
        state = uaa.parse_service_state(SAMPLE_DUMPSYS_SERVICES_RUNNING)
        self.assertEqual(
            state,
            {
                "media_projection_running": True,
                "bot_service_present": True,
                "accessibility_present": True,
                "pid": 23031,
            },
        )

    def test_parse_service_state_stopped(self) -> None:
        state = uaa.parse_service_state("(nothing)")
        self.assertFalse(state["media_projection_running"])
        self.assertFalse(state["bot_service_present"])
        self.assertFalse(state["accessibility_present"])
        self.assertIsNone(state["pid"])

    def test_parse_touchable_overlay_center_skips_not_touchable(self) -> None:
        center = uaa.parse_touchable_overlay_center(SAMPLE_DUMPSYS_WINDOWS)
        self.assertEqual(center, (570, 31))

    def test_parse_touchable_overlay_center_none_when_all_unclickable(self) -> None:
        only_unclickable = """
          Window #6 Window{32ba70b u0 com.steve1316.uma_android_automation}:
            mAttrs={(459,1660)(162x162) ty=APPLICATION_OVERLAY
              fl=NOT_FOCUSABLE NOT_TOUCHABLE HARDWARE_ACCELERATED}
            Frames: frame=[459,1660][621,1822]
        """
        self.assertIsNone(uaa.parse_touchable_overlay_center(only_unclickable))

    def test_find_uaa_start_button_scenario(self) -> None:
        result = uaa.find_uaa_start_button(SAMPLE_UAA_HOME_XML)
        self.assertEqual(result, (800, 345, "Grandmasters"))

    def test_find_uaa_start_button_dailies_skips_toggle_pill(self) -> None:
        result = uaa.find_uaa_start_button(SAMPLE_UAA_DAILIES_XML)
        self.assertEqual(result, (810, 345, "Dailies"))

    def test_find_media_projection_action_accept(self) -> None:
        self.assertEqual(
            uaa.find_media_projection_action(SAMPLE_MP_DIALOG_XML),
            ("accept", 840, 1120),
        )

    def test_find_media_projection_action_android14_spinner(self) -> None:
        self.assertEqual(
            uaa.find_media_projection_action(SAMPLE_MP_ANDROID14_SPINNER_XML),
            ("select_spinner", 540, 905),
        )
        self.assertEqual(
            uaa.find_media_projection_action(SAMPLE_MP_ANDROID14_MENU_XML),
            ("select_entire_screen", 540, 995),
        )

    def test_merge_accessibility_service(self) -> None:
        existing = (
            "com.lhceist41.uma_auto_plus/com.steve1316.automation_library.utils.MyAccessibilityService"
            ":com.bluestacks.BstCommandProcessor/.UiAccessibilityService"
        )
        merged = uaa.merge_accessibility_service(existing)
        self.assertTrue(merged.startswith(existing + ":"))
        self.assertTrue(merged.endswith(uaa.UAA_A11Y_SERVICE))
        # Idempotent.
        self.assertEqual(uaa.merge_accessibility_service(merged), merged)
        # Null / empty handling.
        self.assertEqual(uaa.merge_accessibility_service("null"), uaa.UAA_A11Y_SERVICE)
        self.assertEqual(uaa.merge_accessibility_service(""), uaa.UAA_A11Y_SERVICE)

    def test_has_recent_uaa_logcat(self) -> None:
        self.assertFalse(
            uaa.has_recent_uaa_logcat(
                "12-31 13:26:00.000 D/[UAA]StartModule(23031): StartModule initialized."
            )
        )
        self.assertTrue(
            uaa.has_recent_uaa_logcat(
                "12-31 13:27:39.079 I/[UAA]Companion(23031): [MISC] Popup detected"
            )
        )
        self.assertFalse(uaa.has_recent_uaa_logcat("12-31 13:27:00.000 I/Other(100): ok"))


if __name__ == "__main__":
    unittest.main()
