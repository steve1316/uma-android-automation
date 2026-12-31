import { useMemo, useContext, useRef, useState, useEffect } from "react"
import { View, Text, ScrollView, StyleSheet, NativeModules, Pressable } from "react-native"
import Ionicons from "@react-native-vector-icons/ionicons"
import { useTheme } from "../../context/ThemeContext"
import { DebugContext, BotMetaContext } from "../../context/BotStateContext"
import CustomSlider from "../../components/CustomSlider"
import PageHeader from "../../components/PageHeader"
import WarningContainer from "../../components/WarningContainer"
import SearchableItem from "../../components/SearchableItem"
import ToggleSetting from "../../components/ToggleSetting"
import SystemChecksWizard from "../../components/SystemChecksWizard"
import { SearchPageProvider } from "../../context/SearchPageContext"
import { usePerformanceLogging } from "../../hooks/usePerformanceLogging"
import { Section } from "../../components/ui/section"
import { Row } from "../../components/ui/row"
import { Switch } from "../../components/ui/switch"
import { SectionLabel } from "../../components/ui/section-label"
import { SheetModal } from "../../components/ui/sheet-modal"
import { ModalRadioRow } from "../../components/ui/modal-list"
import { useModalShellStyles } from "../../components/ui/modal-shell-styles"
import { TYPE } from "../../lib/type"
import { SPACING } from "../../lib/spacing"
import { RADII } from "../../lib/radii"
import { Snackbar } from "react-native-paper"
import { useLogcatDump } from "../../hooks/useLogcatDump"
import { DEV_MCP_PORT, devMcpBridge, type DevMcpStatus } from "../../lib/devMcpBridge"
import { copyToClipboard } from "../../lib/utils"
import { DEBUG_TESTS, type DebugTestDescriptor } from "./debugTests"

/** Available recording frame rate options surfaced in the Row+chip selector. */
const FRAME_RATE_OPTIONS = [
    { value: 30, label: "30 FPS" },
    { value: 60, label: "60 FPS" },
] as const

/**
 * The Debug Settings page.
 * Provides controls for debug mode, template matching confidence/scale, screen recording settings (bit rate, frame rate, resolution), and diagnostic tests (template matching, OCR, date, race list,
 * aptitudes).
 */
const DebugSettings = () => {
    usePerformanceLogging("DebugSettings")
    const { colors } = useTheme()
    const { debug, updateDebug } = useContext(DebugContext)
    const { defaultSettings } = useContext(BotMetaContext)
    const scrollViewRef = useRef<ScrollView>(null)
    const modalShellStyles = useModalShellStyles()
    const { dumping, message: logcatMessage, dump: dumpLogcat, clearMessage: clearLogcatMessage } = useLogcatDump()

    /**
     * Handles mutual exclusivity for diagnostic debug tests. When one test is enabled, all others are automatically disabled.
     * @param key The settings key of the test being toggled.
     * @param checked The new checked state.
     */
    const handleDebugTestToggle = (key: DebugTestDescriptor["key"], checked: boolean) => {
        if (checked) {
            const updates = DEBUG_TESTS.reduce((acc, t) => {
                acc[t.key] = t.key === key
                return acc
            }, {} as any)
            updateDebug(updates)
        } else {
            updateDebug({ [key]: false } as any)
        }
    }

    const [deviceIp, setDeviceIp] = useState<string>("<phone-ip>")
    const [frameRatePickerOpen, setFrameRatePickerOpen] = useState(false)

    useEffect(() => {
        if (debug.enableRemoteLogViewer) {
            NativeModules.StartModule.getDeviceIpAddress()
                .then((ip: string) => setDeviceIp(ip))
                .catch(() => setDeviceIp("<phone-ip>"))
        }
    }, [debug.enableRemoteLogViewer])

    const [devMcpStatus, setDevMcpStatus] = useState<DevMcpStatus | null>(null)

    // Poll while the server is on, so the status line shows when an AI coding assistant's bridge connects or drops.
    useEffect(() => {
        const refresh = () => {
            devMcpBridge
                .getStatus()
                .then(setDevMcpStatus)
                .catch(() => {})
        }
        refresh()
        if (!debug.enableDevMcpServer) return
        const timer = setInterval(refresh, 5000)
        return () => clearInterval(timer)
    }, [debug.enableDevMcpServer])

    /**
     * Saves the developer MCP server setting and starts or stops the server right away.
     * @param checked Whether the server should run.
     */
    const handleDevMcpToggle = (checked: boolean) => {
        updateDebug({ enableDevMcpServer: checked })
        devMcpBridge
            .setEnabled(checked)
            .then(setDevMcpStatus)
            .catch((e: Error) => setDevMcpStatus({ running: false, port: DEV_MCP_PORT, error: e.message, clientConnected: false }))
    }

    const styles = useMemo(
        () =>
            StyleSheet.create({
                root: { flex: 1, flexDirection: "column", justifyContent: "center", margin: 10, backgroundColor: colors.bg },
                hostPad: { padding: SPACING.md },
                sectionDescription: { ...TYPE.caption, color: colors.textMuted, lineHeight: 18, paddingHorizontal: SPACING.md, paddingTop: SPACING.sm },
                chip: {
                    ...TYPE.monoLabel,
                    color: colors.brand,
                    paddingHorizontal: SPACING.sm,
                    paddingVertical: 2,
                    backgroundColor: colors.brandSubtle,
                    borderRadius: RADII.pill,
                    overflow: "hidden",
                },
                copyRow: { padding: SPACING.sm, backgroundColor: colors.surfaceRaised, borderRadius: RADII.md, flexDirection: "row", alignItems: "center", gap: SPACING.sm },
            }),
        [colors]
    )

    const rlvUrl = `http://${deviceIp === "10.0.2.15" ? "localhost" : deviceIp}:${debug.remoteLogViewerPort}`

    const currentFrameRateLabel = FRAME_RATE_OPTIONS.find((o) => o.value === debug.recordingFrameRate)?.label ?? "30 FPS"

    return (
        <View style={styles.root}>
            <SearchPageProvider page="DebugSettings" scrollViewRef={scrollViewRef}>
                <PageHeader title="Debug Settings" />
                <ScrollView ref={scrollViewRef} nestedScrollEnabled={true} showsVerticalScrollIndicator={false} showsHorizontalScrollIndicator={false} contentContainerStyle={{ flexGrow: 1 }}>
                    <View className="m-1">
                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Debug Mode */}
                        {/* The slider stays mounted while hidden so search can still find it, so drop its divider and padding too. */}
                        <Section label="Debug Mode" lastDivider={debug.enableDebugMode}>
                            <ToggleSetting
                                id="enable-debug-mode"
                                title="Enable Debug Mode"
                                description="Allows debugging messages in the log and test images to be created in the /temp/ folder."
                                checked={debug.enableDebugMode}
                                onCheckedChange={(checked) => updateDebug({ enableDebugMode: checked })}
                            />
                            <View style={debug.enableDebugMode ? styles.hostPad : undefined}>
                                <CustomSlider
                                    searchId="debug-image-quality"
                                    searchCondition={debug.enableDebugMode}
                                    parentId="enable-debug-mode"
                                    value={debug.debugImageQuality}
                                    placeholder={defaultSettings.debug.debugImageQuality}
                                    onValueChange={(value) => updateDebug({ debugImageQuality: value })}
                                    onSlidingComplete={(value) => updateDebug({ debugImageQuality: value })}
                                    min={30}
                                    max={100}
                                    step={5}
                                    label="Debug Image Quality"
                                    labelUnit="%"
                                    showValue={true}
                                    showLabels={true}
                                    description="Sets the JPEG quality of the debug images saved in the debug bundle. Lower values make smaller zip files but blurrier images."
                                />
                            </View>
                        </Section>
                        {debug.enableDebugMode && (
                            <WarningContainer style={{ marginTop: 0, marginBottom: SPACING.md }}>
                                ⚠️ Significantly extends the average runtime of the bot due to increased IO operations.
                            </WarningContainer>
                        )}

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Screenshots */}
                        <Section label="Screenshots">
                            <ToggleSetting
                                id="enable-turn-screenshots"
                                title="Save Turn Screenshots"
                                description="Saves a full-resolution screenshot on each turn into screenshots/debug/ for OCR and visual debugging. Automatically pruned after the retention window."
                                checked={debug.enableTurnScreenshots}
                                onCheckedChange={(checked) => updateDebug({ enableTurnScreenshots: checked })}
                            />
                            <View style={debug.enableTurnScreenshots ? styles.hostPad : undefined}>
                                <CustomSlider
                                    searchId="turn-screenshot-retention-days"
                                    searchCondition={debug.enableTurnScreenshots}
                                    parentId="enable-turn-screenshots"
                                    value={debug.turnScreenshotRetentionDays}
                                    placeholder={defaultSettings.debug.turnScreenshotRetentionDays}
                                    onValueChange={(value) => updateDebug({ turnScreenshotRetentionDays: value })}
                                    onSlidingComplete={(value) => updateDebug({ turnScreenshotRetentionDays: value })}
                                    min={1}
                                    max={30}
                                    step={1}
                                    label="Turn Screenshot Retention"
                                    labelUnit=" days"
                                    showValue={true}
                                    showLabels={true}
                                    description="Deletes per-turn debug screenshot folders older than this many days on run start. Error screenshots are never auto-deleted."
                                />
                            </View>
                            <ToggleSetting
                                id="enable-error-screenshots"
                                title="Save Error Screenshots"
                                description="Saves a lossless PNG screenshot into screenshots/error/ whenever an error or restartable hang occurs. Kept indefinitely until you delete it."
                                checked={debug.enableErrorScreenshots}
                                onCheckedChange={(checked) => updateDebug({ enableErrorScreenshots: checked })}
                            />
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Image/OCR Recognition */}
                        <Section label="Image/OCR Recognition">
                            <View style={styles.hostPad}>
                                <CustomSlider
                                    searchId="template-match-confidence"
                                    value={debug.templateMatchConfidence}
                                    placeholder={defaultSettings.debug.templateMatchConfidence}
                                    onValueChange={(value) => updateDebug({ templateMatchConfidence: value })}
                                    onSlidingComplete={(value) => updateDebug({ templateMatchConfidence: value })}
                                    min={0.5}
                                    max={1.0}
                                    step={0.01}
                                    label="Template Match Confidence"
                                    labelUnit=""
                                    showValue={true}
                                    showLabels={true}
                                    description="Sets the minimum confidence level for template matching with 1080p as the baseline. Consider lowering this to something like 0.7 or 70% at lower resolutions. Making it too low will cause the bot to match on too many things as false positives."
                                />
                            </View>
                            <View style={styles.hostPad}>
                                <CustomSlider
                                    searchId="template-match-custom-scale"
                                    value={debug.templateMatchCustomScale}
                                    placeholder={defaultSettings.debug.templateMatchCustomScale}
                                    onValueChange={(value) => updateDebug({ templateMatchCustomScale: value })}
                                    onSlidingComplete={(value) => updateDebug({ templateMatchCustomScale: value })}
                                    min={0.5}
                                    max={3.0}
                                    step={0.01}
                                    label="Template Match Custom Scale"
                                    labelUnit=""
                                    showValue={true}
                                    showLabels={true}
                                    description="Manually set the scale to do template matching. The Basic Template Matching Test can help find your recommended scale. Making it too low or too high will cause the bot to match on too little or too many things as false positives."
                                />
                            </View>
                            <View style={styles.hostPad}>
                                <CustomSlider
                                    searchId="ocr-threshold"
                                    value={debug.ocrThreshold}
                                    placeholder={defaultSettings.debug.ocrThreshold}
                                    onValueChange={(value: number) => updateDebug({ ocrThreshold: value })}
                                    onSlidingComplete={(value: number) => updateDebug({ ocrThreshold: value })}
                                    min={100}
                                    max={255}
                                    step={5}
                                    label="OCR Threshold"
                                    labelUnit=""
                                    showValue={true}
                                    showLabels={true}
                                    description="The brightness threshold used to distinguish text from the background during OCR. Note: This setting does not affect high-precision features like Stat Detection or Training Failure Chance detection, as they use specialized processing."
                                />
                            </View>
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Remote Log Viewer */}
                        <Section label="Remote Log Viewer">
                            <View style={{ padding: SPACING.md, gap: SPACING.sm }}>
                                <Text style={[TYPE.caption, { color: colors.textMuted }]}>
                                    Starts an HTTP server on this device when the bot runs. Open the URL shown below in a browser on your computer to view logs in real-time.
                                </Text>
                                <View style={{ flexDirection: "row", alignItems: "center", gap: SPACING.sm, paddingVertical: SPACING.md }}>
                                    <View style={{ width: 28, height: 28, borderRadius: 999, backgroundColor: colors.brandSubtle, alignItems: "center", justifyContent: "center" }}>
                                        <Ionicons name="cellular-outline" size={14} color={colors.brand} />
                                    </View>
                                    <View style={{ flex: 1 }}>
                                        <Text style={{ ...TYPE.body, color: colors.text, fontWeight: "600" as const }}>Remote Log Viewer</Text>
                                        <Text style={{ ...TYPE.caption, color: colors.textMuted }}>Same WiFi required</Text>
                                    </View>
                                    <SearchableItem
                                        id="settings-enable-remote-log-viewer"
                                        title="Enable Remote Log Viewer"
                                        description="Starts an HTTP server on this device when the bot runs. Open the URL shown below in a browser on your computer to view logs in real-time."
                                    >
                                        <Switch checked={debug.enableRemoteLogViewer} onCheckedChange={(checked) => updateDebug({ enableRemoteLogViewer: checked })} />
                                    </SearchableItem>
                                </View>
                                {debug.enableRemoteLogViewer && (
                                    <>
                                        <Pressable onPress={() => copyToClipboard(rlvUrl).catch(() => {})} android_ripple={{ color: colors.ripple, foreground: true }} style={styles.copyRow}>
                                            <Text style={{ ...TYPE.monoLabel, color: colors.brand, flex: 1 }}>{rlvUrl}</Text>
                                            <Ionicons name="copy-outline" size={14} color={colors.textMuted} />
                                        </Pressable>
                                        <Text style={{ ...TYPE.caption, color: colors.textMuted }}>Port {debug.remoteLogViewerPort} · Active</Text>
                                        <CustomSlider
                                            searchId="settings-remote-log-viewer-port"
                                            searchCondition={debug.enableRemoteLogViewer}
                                            parentId="settings-enable-remote-log-viewer"
                                            value={debug.remoteLogViewerPort}
                                            placeholder={defaultSettings.debug.remoteLogViewerPort}
                                            onValueChange={(value) => updateDebug({ remoteLogViewerPort: value })}
                                            onSlidingComplete={(value) => updateDebug({ remoteLogViewerPort: value })}
                                            min={1024}
                                            max={65535}
                                            step={1}
                                            showValue
                                            showLabels
                                            label="Server Port"
                                            description="Port number for the log stream server. Change only if the default conflicts with another service."
                                        />
                                        {deviceIp === "10.0.2.15" && (
                                            <Text style={{ ...TYPE.caption, color: colors.warningText }}>
                                                Emulator detected - direct connection to {deviceIp} will fail. Use ADB port forwarding instead.
                                            </Text>
                                        )}
                                    </>
                                )}
                            </View>
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Developer MCP Server */}
                        <Section label="Developer MCP Server">
                            <ToggleSetting
                                id="settings-enable-dev-mcp-server"
                                title="Enable Developer MCP Server"
                                description="Lets an AI coding assistant on your computer read the bot's status, logs, screen, and saved frames over ADB, and hold it to tap through screens. For development only."
                                checked={debug.enableDevMcpServer}
                                onCheckedChange={handleDevMcpToggle}
                            />
                            {debug.enableDevMcpServer && (
                                <View style={{ padding: SPACING.md, gap: SPACING.sm }}>
                                    <Text style={{ ...TYPE.caption, color: devMcpStatus?.running ? colors.textMuted : colors.warningText }}>
                                        {devMcpStatus?.running
                                            ? `Running on 127.0.0.1:${devMcpStatus.port} · ${devMcpStatus.clientConnected ? "Assistant connected" : "Waiting for an assistant"}`
                                            : `Not running${devMcpStatus?.error ? `: ${devMcpStatus.error}` : ""}`}
                                    </Text>
                                    <Text style={{ ...TYPE.caption, color: colors.textMuted }}>Add scripts/uma_mcp.py as an MCP server in your AI coding assistant, or open the repo in one that reads .mcp.json. The bridge runs adb forward on its own.</Text>
                                </View>
                            )}
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Screen Recording Settings */}
                        <Section label="Screen Recording Settings" firstDivider={false} noDividers={!debug.enableScreenRecording}>
                            <View style={{ padding: SPACING.md, paddingBottom: 0 }}>
                                <Text style={[TYPE.caption, { color: colors.textMuted }]}>Configure the quality settings for screen recording.</Text>
                            </View>
                            <ToggleSetting
                                id="enable-screen-recording"
                                title="Enable Screen Recording"
                                description="Records the screen while the bot is running. The mp4 file will be saved to the /recordings folder of the app's data directory. Note that performance and battery life may be impacted while recording."
                                checked={debug.enableScreenRecording}
                                onCheckedChange={(checked) => updateDebug({ enableScreenRecording: checked })}
                            />
                            <View style={{ paddingHorizontal: SPACING.md }}>
                                <CustomSlider
                                    searchId="recording-bit-rate"
                                    searchCondition={debug.enableScreenRecording}
                                    parentId="enable-screen-recording"
                                    value={debug.recordingBitRate}
                                    placeholder={defaultSettings.debug.recordingBitRate}
                                    onValueChange={(value) => updateDebug({ recordingBitRate: value })}
                                    onSlidingComplete={(value) => updateDebug({ recordingBitRate: value })}
                                    min={1}
                                    max={20}
                                    step={1}
                                    label="Recording Quality (Bit Rate)"
                                    labelUnit=" Mbps"
                                    showValue={true}
                                    showLabels={true}
                                    description="Sets the video bit rate for screen recording. Higher values produce better quality but larger file sizes."
                                />
                            </View>
                            {debug.enableScreenRecording && (
                                <SearchableItem
                                    id="recording-frame-rate"
                                    title="Recording Frame Rate"
                                    description="Sets the frame rate for screen recording."
                                    parentId="enable-screen-recording"
                                    condition={debug.enableScreenRecording}
                                >
                                    <Row
                                        title="Recording Frame Rate"
                                        description="Sets the frame rate for screen recording."
                                        onPress={() => setFrameRatePickerOpen(true)}
                                        right={<Text style={styles.chip}>{currentFrameRateLabel}</Text>}
                                    />
                                </SearchableItem>
                            )}
                            <View style={debug.enableScreenRecording ? styles.hostPad : undefined}>
                                <CustomSlider
                                    searchId="recording-resolution-scale"
                                    searchCondition={debug.enableScreenRecording}
                                    parentId="enable-screen-recording"
                                    value={debug.recordingResolutionScale}
                                    placeholder={defaultSettings.debug.recordingResolutionScale}
                                    onValueChange={(value) => updateDebug({ recordingResolutionScale: value })}
                                    onSlidingComplete={(value) => updateDebug({ recordingResolutionScale: value })}
                                    min={0.25}
                                    max={1.0}
                                    step={0.05}
                                    label="Recording Resolution Scale"
                                    labelUnit=""
                                    showValue={true}
                                    showLabels={true}
                                    description="Scales the recording resolution. Lower values produce smaller file sizes but lower quality. 1.0 = full resolution, 0.5 = half resolution."
                                />
                            </View>
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            System Checks (wizard) */}
                        <Section label="System Checks">
                            <SystemChecksWizard embeddedInWizard />
                        </Section>

                        <Section label="DEBUG SETTINGS">
                            <ToggleSetting
                                id="settings-enable-message-id-display"
                                title="Enable Message ID Display"
                                description="Shows message IDs in the message log to help with debugging."
                                checked={debug.enableMessageIdDisplay}
                                onCheckedChange={(checked) => updateDebug({ enableMessageIdDisplay: checked })}
                            />
                        </Section>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Debug Tests */}
                        <View style={{ marginTop: SPACING.sm, marginBottom: SPACING.lg }}>
                            <SectionLabel label="Debug Tests" />
                            <View style={{ backgroundColor: colors.surface, borderRadius: RADII.lg, borderWidth: 1, borderColor: colors.borderHair, overflow: "hidden" }}>
                                <View style={{ padding: SPACING.md, paddingBottom: 0 }}>
                                    <Text style={[TYPE.caption, { color: colors.textMuted, lineHeight: 18, marginBottom: SPACING.sm }]}>
                                        Run diagnostic tests to verify template matching and OCR functionality.
                                    </Text>
                                    <WarningContainer style={{ marginTop: 0 }}>
                                        {"⚠️ Only one debug test can be enabled at a time. \n\nHaving Debug Mode enabled will output more helpful logs."}
                                    </WarningContainer>
                                </View>
                                {DEBUG_TESTS.map((test, idx) => (
                                    <View key={test.key}>
                                        <ToggleSetting
                                            id={test.searchId}
                                            title={test.title}
                                            description={test.description}
                                            checked={!!debug[test.key]}
                                            onCheckedChange={(checked) => handleDebugTestToggle(test.key, checked)}
                                        />
                                        {idx < DEBUG_TESTS.length - 1 && <View style={{ height: 1, backgroundColor: colors.borderHair, marginLeft: SPACING.lg }} />}
                                    </View>
                                ))}
                            </View>
                        </View>

                        {/* //////////////////////////////////////////////////////////////////////////////////////////////////
                            //////////////////////////////////////////////////////////////////////////////////////////////////
                            Diagnostics */}
                        <Section label="Diagnostics" firstDivider={false}>
                            <Text style={styles.sectionDescription}>
                                {
                                    "Saves this app's recent logcat output to a timestamped .txt file at the root of your storage folder. The 6-hour window is capped by the device's log buffer size. To increase it, enable Developer Options (tap Build number 7 times under Settings > About phone), then raise Logger buffer sizes in Developer options."
                                }
                            </Text>
                            <SearchableItem
                                id="dump-logcat"
                                title="Dump logcat (last 6h)"
                                description="Saves this app's recent logcat output to a timestamped .txt file at the root of your storage folder."
                            >
                                <View style={styles.hostPad}>
                                    <Pressable
                                        onPress={dumpLogcat}
                                        disabled={dumping}
                                        android_ripple={{ color: colors.ripple, foreground: true }}
                                        style={{
                                            padding: SPACING.sm,
                                            backgroundColor: colors.surfaceRaised,
                                            borderRadius: RADII.md,
                                            flexDirection: "row",
                                            alignItems: "center",
                                            gap: SPACING.sm,
                                            opacity: dumping ? 0.6 : 1,
                                        }}
                                    >
                                        <Ionicons name="download-outline" size={16} color={colors.brand} />
                                        <Text style={{ ...TYPE.monoLabel, color: colors.brand, flex: 1 }}>{dumping ? "Dumping logcat..." : "Dump logcat (last 6h)"}</Text>
                                    </Pressable>
                                </View>
                            </SearchableItem>
                        </Section>
                    </View>
                </ScrollView>
            </SearchPageProvider>

            <SheetModal
                visible={frameRatePickerOpen}
                onRequestClose={() => setFrameRatePickerOpen(false)}
                header={
                    <View style={modalShellStyles.modalHeaderRow}>
                        <Text style={modalShellStyles.modalTitleMono}>RECORDING FRAME RATE</Text>
                        <Pressable
                            style={modalShellStyles.modalCloseChip}
                            onPress={() => setFrameRatePickerOpen(false)}
                            android_ripple={{ color: colors.ripple, foreground: true }}
                            accessibilityLabel="Close"
                        >
                            <Ionicons name="close" size={18} color={colors.text} />
                        </Pressable>
                    </View>
                }
                footer={null}
            >
                <View style={modalShellStyles.modalBodyList}>
                    {FRAME_RATE_OPTIONS.map((o) => (
                        <ModalRadioRow
                            key={o.value}
                            label={o.label}
                            selected={o.value === debug.recordingFrameRate}
                            onPress={() => {
                                updateDebug({ recordingFrameRate: o.value })
                                setFrameRatePickerOpen(false)
                            }}
                        />
                    ))}
                </View>
            </SheetModal>
            <Snackbar visible={logcatMessage !== null} onDismiss={clearLogcatMessage} duration={4000} style={{ backgroundColor: colors.surfaceRaised, borderRadius: 10 }}>
                {logcatMessage ?? ""}
            </Snackbar>
        </View>
    )
}

export default DebugSettings
