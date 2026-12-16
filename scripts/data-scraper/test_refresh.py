import json
from datetime import date, datetime, timezone
from pathlib import Path

import refresh

CHAR_CARDS = [
    {"card_id": 102101, "name_en": "Tamamo Cross", "version": None, "release_en": "2025-06-26"},
    {"card_id": 102143, "name_en": "Tamamo Cross", "version": "fall_festival", "release_en": "2026-09-07"},
    {"card_id": 100846, "name_en": "Vodka", "version": "christmas", "release_en": "2026-09-28"},
    {"card_id": 104901, "name_en": "Nakayama Festa", "version": None, "release_en": "2026-09-15"},
    {"card_id": 199901, "name_en": "Future Girl", "version": None, "release_en": "2027-01-01"},
    {"card_id": 199902, "name_en": "JP Only", "version": None, "release_en": None},
]
SUPPORT_CARDS = [
    {"support_id": 30120, "char_name": "Yaeno Muteki", "release_en": "2026-09-07"},
    {"support_id": 30125, "char_name": "Sakura Laurel", "release_en": "2026-09-28"},
    {"support_id": 30999, "char_name": "The Throne's Assemblage", "name_en_gl": "Heirs to the Throne", "release_en": "2026-09-29"},
]


def test_released_cards_drops_future_and_undated():
    released = refresh.released_cards(CHAR_CARDS, SUPPORT_CARDS, "2026-10-04")
    assert [c["card_id"] for c in released["character"]] == [102101, 102143, 100846, 104901]
    assert [c["support_id"] for c in released["support"]] == [30120, 30125, 30999]


def test_new_cards_excludes_included_ids():
    released = refresh.released_cards(CHAR_CARDS, SUPPORT_CARDS, "2026-10-04")
    fresh = refresh.new_cards(released, {"character": [102101, 102143], "support": [30120]})
    assert [c["card_id"] for c in fresh["character"]] == [100846, 104901]
    assert [c["support_id"] for c in fresh["support"]] == [30125, 30999]


def test_character_label_maps_outfit_codes():
    assert refresh.character_label(CHAR_CARDS[0]) == "Tamamo Cross"
    assert refresh.character_label(CHAR_CARDS[1]) == "Tamamo Cross (Festival)"
    assert refresh.character_label(CHAR_CARDS[2]) == "Vodka (Christmas)"
    assert refresh.character_label({"name_en": "X", "version": "summer_camp"}) == "X (Summer Camp)"


def test_support_label_prefers_the_global_name():
    assert refresh.support_label(SUPPORT_CARDS[2]) == "Heirs to the Throne"


def test_build_label_prefers_newest_trainee_then_support_then_date():
    trainee = {"character": [CHAR_CARDS[3], CHAR_CARDS[2]], "support": [SUPPORT_CARDS[1]]}
    assert refresh.build_label(trainee, "2026-10-04") == "Vodka (Christmas) 2026-09-28"
    support_only = {"character": [], "support": [SUPPORT_CARDS[0], SUPPORT_CARDS[1]]}
    assert refresh.build_label(support_only, "2026-10-04") == "Sakura Laurel 2026-09-28"
    assert refresh.build_label({"character": [], "support": []}, "2026-10-04") == "2026-10-04"
    assert refresh.commit_subject("Vodka (Christmas) 2026-09-28") == "Update game data up to Vodka (Christmas) 2026-09-28"


def test_file_md5_ignores_crlf(tmp_path: Path):
    lf = tmp_path / "lf.json"
    crlf = tmp_path / "crlf.json"
    lf.write_bytes(b'{\n    "a": 1\n}\n')
    crlf.write_bytes(b'{\r\n    "a": 1\r\n}\r\n')
    assert refresh.file_md5(lf) == refresh.file_md5(crlf) == "e7b14d5dfc9c22649d62e565e83b1256"


GOOD = {
    "characters.json": {"Vodka": {"Event A": ["Speed +10"]}, "Nakayama Festa": {"Event B": ["Guts +10"]}},
    "supports.json": {"Sakura Laurel": {"Event C": ["Stamina +5"]}},
    "skills.json": {"Skill A": {"id": 1, "name_en": "Skill A", "icon_id": 10011}},
    "epithets.json": {"Ep": {"name": "Ep", "bullet_points": ["Win"]}},
    "characterPresets.json": {
        "Vodka": {"name": "Vodka", "distanceAptitudes": {}, "surfaceAptitudes": {}},
        "Nakayama Festa": {"name": "Nakayama Festa", "distanceAptitudes": {}, "surfaceAptitudes": {}},
    },
    "character_objectives.json": {
        "Vodka": {"name": "Vodka", "mandatoryRaces": []},
        "Nakayama Festa": {"name": "Nakayama Festa", "mandatoryRaces": []},
    },
    "traineeCards.json": {
        "100846": {"name": "Vodka", "title": "[Christmas]", "aptitudes": {}, "growth": {}},
        "104901": {"name": "Nakayama Festa", "title": "[Base]", "aptitudes": {}, "growth": {}},
    },
    "supportCards.json": {"30125": {"name": "Sakura Laurel", "title": "[Card]", "type": "Speed", "rarity": "SSR"}},
}
FRESH = {"character": [CHAR_CARDS[2], CHAR_CARDS[3]], "support": [SUPPORT_CARDS[1]]}


def test_find_problems_passes_good_data():
    assert refresh.find_problems(GOOD, GOOD, FRESH) == []


def test_find_problems_flags_shrink_bad_json_and_bad_shape():
    new = dict(GOOD)
    new["supports.json"] = {}
    new["skills.json"] = None
    new["epithets.json"] = {"Ep": {"name": "Ep"}}
    problems = refresh.find_problems(GOOD, new, {"character": [], "support": []})
    assert "supports.json: entry count dropped from 1 to 0" in problems
    assert "skills.json: missing or not valid JSON" in problems
    assert "epithets.json: Ep is missing bullet_points" in problems


def test_find_problems_flags_incomplete_new_trainee_and_support():
    new = json.loads(json.dumps(GOOD))
    del new["characters.json"]["Nakayama Festa"]
    del new["character_objectives.json"]["Nakayama Festa"]
    new["supports.json"] = {"Other": {"E": ["x"]}}
    problems = refresh.find_problems({}, new, FRESH)
    assert "new trainee Nakayama Festa has no entry in characters.json" in problems
    assert "new trainee Nakayama Festa has no entry in character_objectives.json" in problems
    assert "new support card Sakura Laurel has no entry in supports.json" in problems


def test_find_problems_flags_new_cards_missing_from_catalogs():
    new = json.loads(json.dumps(GOOD))
    del new["traineeCards.json"]["104901"]
    new["supportCards.json"] = {}
    problems = refresh.find_problems({}, new, FRESH)
    assert "new character card 104901 has no entry in traineeCards.json" in problems
    assert "new support card 30125 has no entry in supportCards.json" in problems


def test_find_problems_flags_empty_event_lists():
    new = json.loads(json.dumps(GOOD))
    new["characters.json"]["Vodka"] = {}
    assert "characters.json: Vodka has no events" in refresh.find_problems(GOOD, new, {"character": [], "support": []})


def test_plan_work_reports_moved_ids_and_new_cards():
    index = {name: "a" for name in refresh.WATCHED_DATASETS}
    saved = dict(index)
    none = {"character": [], "support": []}
    assert refresh.plan_work(index, saved, none) == []
    saved["support-cards"] = "old"
    assert refresh.plan_work(index, saved, none) == ["support-cards moved"]
    assert refresh.plan_work(index, index, FRESH) == ["new trainee Vodka (Christmas)", "new trainee Nakayama Festa", "new support card Sakura Laurel"]


def test_merge_included_adds_fresh_ids_sorted():
    merged = refresh.merge_included({"character": [5], "support": [9]}, FRESH)
    assert merged == {"character": [5, 100846, 104901], "support": [9, 30125]}


def test_write_data_version_hashes_every_updatable_file(tmp_path, monkeypatch):
    for name in refresh.UPDATABLE_FILES:
        (tmp_path / name).write_text("{}\n", encoding="utf-8")
    monkeypatch.setattr(refresh, "DATA_DIR", tmp_path)
    monkeypatch.setattr(refresh, "DATA_VERSION_PATH", tmp_path / "data_version.json")
    stamp = refresh.write_data_version("Vodka (Christmas) 2026-09-28", datetime(2026, 10, 4, 12, 0, 5, tzinfo=timezone.utc))
    on_disk = json.loads((tmp_path / "data_version.json").read_text(encoding="utf-8"))
    assert on_disk == stamp
    assert stamp["version"] == "2026-10-04T12:00:05Z"
    assert stamp["minAppVersion"] == refresh.MIN_APP_VERSION
    assert sorted(stamp["files"]) == sorted(refresh.UPDATABLE_FILES)


def _finalize_env(tmp_path, monkeypatch, fresh, included):
    """Points `refresh` at tmp files so `main` runs offline.

    Args:
        tmp_path: The pytest tmp directory.
        monkeypatch: The pytest monkeypatch fixture.
        fresh: The cards `_fresh_cards` should return.
        included: The starting `included_cards.json` contents.

    Returns:
        The path `GITHUB_OUTPUT` points at.
    """
    for name in refresh.UPDATABLE_FILES:
        (tmp_path / name).write_text("{}\n", encoding="utf-8")
    included_path = tmp_path / "included_cards.json"
    included_path.write_text(json.dumps(included), encoding="utf-8")
    out = tmp_path / "gh_output"
    monkeypatch.setattr(refresh, "DATA_DIR", tmp_path)
    monkeypatch.setattr(refresh, "DATA_VERSION_PATH", tmp_path / "data_version.json")
    monkeypatch.setattr(refresh, "INCLUDED_CARDS_PATH", included_path)
    monkeypatch.setattr(refresh, "_fresh_cards", lambda today, included=None: fresh)
    monkeypatch.setenv("GITHUB_OUTPUT", str(out))
    return out


def test_finalize_without_data_change_records_new_card_ids(tmp_path, monkeypatch):
    out = _finalize_env(tmp_path, monkeypatch, FRESH, {"character": [1], "support": [2]})
    assert refresh.main(["finalize", "--data-changed", "false"]) == 0
    lines = out.read_text(encoding="utf-8").splitlines()
    assert "commit=true" in lines
    assert f"subject=Record cards released up to {date.today().isoformat()}" in lines
    assert json.loads((tmp_path / "included_cards.json").read_text(encoding="utf-8")) == {"character": [1, 100846, 104901], "support": [2, 30125]}
    assert not (tmp_path / "data_version.json").exists()


def test_finalize_with_data_change_stamps_version(tmp_path, monkeypatch):
    out = _finalize_env(tmp_path, monkeypatch, FRESH, {"character": [], "support": []})
    assert refresh.main(["finalize", "--data-changed", "true"]) == 0
    lines = out.read_text(encoding="utf-8").splitlines()
    assert "commit=true" in lines
    assert "subject=Update game data up to Vodka (Christmas) 2026-09-28" in lines
    assert (tmp_path / "data_version.json").exists()


def test_finalize_with_nothing_new_does_not_commit(tmp_path, monkeypatch):
    none = {"character": [], "support": []}
    out = _finalize_env(tmp_path, monkeypatch, none, {"character": [1], "support": [2]})
    assert refresh.main(["finalize", "--data-changed", "false"]) == 0
    assert "commit=false" in out.read_text(encoding="utf-8").splitlines()
    assert not (tmp_path / "data_version.json").exists()


def test_check_fails_when_head_copy_is_unreadable(monkeypatch, capsys):
    def fake_load(at_head):
        data = json.loads(json.dumps(GOOD))
        data = {name: data.get(name, {}) for name in refresh.UPDATABLE_FILES}
        if at_head:
            data["supports.json"] = None
        return data

    monkeypatch.setattr(refresh, "_load_data", fake_load)
    monkeypatch.setattr(refresh, "_fresh_cards", lambda today, included=None: {"character": [], "support": []})
    assert refresh.main(["check"]) == 1
    assert "supports.json: could not read the HEAD copy" in capsys.readouterr().out


def test_check_allows_a_renamed_support_card_but_not_a_lost_one(monkeypatch, capsys):
    def fake_load(at_head):
        data = {name: json.loads(json.dumps(GOOD.get(name, {}))) for name in refresh.UPDATABLE_FILES}
        data["supports.json"]["Heirs to the Throne"] = {"Event D": ["Speed +5"]}
        if at_head:
            data["supports.json"]["The Throne's Assemblage"] = {"Event D": ["Speed +5"]}
            data["supports.json"].update(lost)
        return data

    lost = {}
    monkeypatch.setattr(refresh, "_load_data", fake_load)
    monkeypatch.setattr(refresh, "_released", lambda today: {"character": [], "support": SUPPORT_CARDS})
    monkeypatch.setattr(refresh, "_fresh_cards", lambda today, included=None: {"character": [], "support": []})
    assert refresh.main(["check"]) == 0
    lost["Yaeno Muteki"] = {"Event E": ["Power +5"]}
    assert refresh.main(["check"]) == 1
    assert "supports.json: entry count dropped from 3 to 2" in capsys.readouterr().out


def test_find_problems_flags_emptied_epithet_restrictions():
    old = json.loads(json.dumps(GOOD))
    old["epithets.json"] = {
        "Ep": {"name": "Ep", "bullet_points": ["Win"], "characters": ["Vodka"]},
        "Ep2": {"name": "Ep2", "bullet_points": ["Win"], "characters": []},
    }
    new = json.loads(json.dumps(GOOD))
    new["epithets.json"] = {
        "Ep": {"name": "Ep", "bullet_points": ["Win"], "characters": []},
        "Ep2": {"name": "Ep2", "bullet_points": ["Win"], "characters": []},
    }
    problems = refresh.find_problems(old, new, {"character": [], "support": []})
    assert "epithets.json: character-restricted epithets dropped from 1 to 0" in problems


def test_find_problems_flags_lost_skill_tiers_and_evaluation_points():
    old = json.loads(json.dumps(GOOD))
    old["skills.json"] = {
        "Skill A": {"id": 1, "name_en": "Skill A", "icon_id": 10011, "community_tier": 0, "eval_pt": 120},
        "Skill B": {"id": 2, "name_en": "Skill B", "icon_id": 10012, "community_tier": 2, "eval_pt": 0},
    }
    new = json.loads(json.dumps(old))
    for skill in new["skills.json"].values():
        skill["community_tier"] = None
        skill["eval_pt"] = 0
    problems = refresh.find_problems(old, new, {"character": [], "support": []})
    assert "skills.json: skills with a community tier dropped from 2 to 1" not in problems
    assert "skills.json: skills with a community tier dropped from 2 to 0" in problems
    assert "skills.json: skills with evaluation points dropped from 1 to 0" in problems
