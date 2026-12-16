import pytest
import requests

import main


class _Boom:
    def start(self):
        raise ValueError("bad row")


class _Offline:
    def start(self):
        raise requests.exceptions.ConnectionError("no route")


def test_non_retryable_failure_is_recorded():
    main._run_failures.clear()
    main.run_scraper_with_retry(_Boom(), retries=0)
    assert main._run_failures == ["_Boom: ValueError: bad row"]


def test_network_failure_after_retries_is_recorded():
    main._run_failures.clear()
    main.run_scraper_with_retry(_Offline(), retries=0, backoff=0)
    assert main._run_failures == ["_Offline: ConnectionError: no route"]


def test_event_data_retries_a_dropped_connection(monkeypatch):
    calls = []

    def flaky_get(url, headers, timeout):
        calls.append(url)
        if len(calls) == 1:
            raise requests.exceptions.ConnectionError("Remote end closed connection without response")
        return _FakeResponse({"pageProps": {"eventData": {"en": '{"random": []}'}}})

    monkeypatch.setattr(main, "_gametora_build_id", "build")
    monkeypatch.setattr(main.requests, "get", flaky_get)
    assert main.fetch_gametora_event_data("supports", "card", backoff=0) == {"random": []}
    assert len(calls) == 2


def test_event_data_gives_up_after_retries(monkeypatch):
    def dead_get(url, headers, timeout):
        raise requests.exceptions.ConnectionError("no route")

    monkeypatch.setattr(main, "_gametora_build_id", "build")
    monkeypatch.setattr(main.requests, "get", dead_get)
    with pytest.raises(requests.exceptions.ConnectionError):
        main.fetch_gametora_event_data("supports", "card", retries=1, backoff=0)


def test_character_name_prefers_name_en():
    assert main.character_name({"name_en": "A", "en_name": "B"}) == "A"
    assert main.character_name({"en_name": "B"}) == "B"
    assert main.character_name({}) is None


def test_character_presets_use_name_en(monkeypatch):
    datasets = {
        "characters": [{"char_id": 1, "name_en": "Test Girl", "playable_en": True}],
        "character-cards": [{"card_id": 100101, "char_id": 1, "aptitude": ["A", "G", "F", "C", "A", "B", "A", "A", "B", "C"]}],
    }
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: datasets[name])
    monkeypatch.setattr(main.CharacterPresetScraper, "save_data", lambda self: None)
    scraper = main.CharacterPresetScraper()
    scraper.start()
    assert scraper.data["Test Girl"]["distanceAptitudes"] == {"Sprint": "F", "Mile": "C", "Medium": "A", "Long": "B"}


def test_trainee_cards_keep_every_global_outfit_with_title_and_grades(monkeypatch):
    datasets = {
        "characters": [{"char_id": 1, "name_en": "Test Girl", "playable_en": True}],
        "character-cards": [
            {"card_id": 100101, "char_id": 1, "title_en_gl": "[Base Outfit]", "release_en": "2025-01-01", "aptitude": list("AGFCABAABC"), "stat_bonus": [10, 0, 20, 0, 0]},
            {"card_id": 100102, "char_id": 1, "title_en_gl": "[Second Outfit]", "release_en": "2025-06-01", "aptitude": list("AGFBAAGABA"), "stat_bonus": [0, 10, 0, 10, 10]},
            {"card_id": 100103, "char_id": 1, "title_en_gl": "[JP Only]", "release_en": None, "aptitude": list("AGFBAAGABA"), "stat_bonus": [0, 0, 0, 0, 0]},
        ],
    }
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: datasets[name])
    monkeypatch.setattr(main.TraineeCardScraper, "_read_existing", lambda self: {})
    monkeypatch.setattr(main.TraineeCardScraper, "save_data", lambda self: None)
    scraper = main.TraineeCardScraper()
    scraper.start()
    assert sorted(scraper.data) == ["100101", "100102"]
    card = scraper.data["100102"]
    assert card["name"] == "Test Girl" and card["title"] == "[Second Outfit]"
    assert card["aptitudes"] == {"turf": "A", "dirt": "G", "sprint": "F", "mile": "B", "medium": "A", "long": "A", "front": "G", "pace": "A", "late": "B", "end": "A"}
    assert card["growth"] == {"speed": 0, "stamina": 10, "power": 0, "guts": 10, "wit": 10}


def test_trainee_cards_merge_additively(monkeypatch):
    datasets = {
        "characters": [{"char_id": 1, "name_en": "Test Girl", "playable_en": True}],
        "character-cards": [{"card_id": 100101, "char_id": 1, "title_en_gl": "[New Title]", "release_en": "2025-01-01", "aptitude": list("AGFCABAABC"), "stat_bonus": [0, 0, 0, 0, 0]}],
    }
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: datasets[name])
    monkeypatch.setattr(main.TraineeCardScraper, "_read_existing", lambda self: {"100101": {"name": "Test Girl", "title": "[Curated Title]"}})
    monkeypatch.setattr(main.TraineeCardScraper, "save_data", lambda self: None)
    scraper = main.TraineeCardScraper()
    scraper.start()
    assert scraper.data["100101"]["title"] == "[Curated Title]"


def test_support_cards_keep_title_type_and_rarity(monkeypatch):
    datasets = {
        "support-cards": [
            {"support_id": 30107, "char_name": "Maruzensky", "title_en": "[Sentimental Flare ♪]", "type": "speed", "rarity": 3, "release_en": "2025-01-01"},
            {"support_id": 30999, "char_name": "The Throne's Assemblage", "name_en_gl": "Heirs to the Throne", "title_en": "[Group Card]", "type": "group", "rarity": 3, "release_en": "2025-01-01"},
            {"support_id": 31000, "char_name": "Future Girl", "title_en": "[Not Yet]", "type": "wit", "rarity": 3, "release_en": None},
        ],
    }
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: datasets[name])
    monkeypatch.setattr(main.SupportCardCatalogScraper, "_read_existing", lambda self: {})
    monkeypatch.setattr(main.SupportCardCatalogScraper, "save_data", lambda self: None)
    scraper = main.SupportCardCatalogScraper()
    scraper.start()
    assert sorted(scraper.data) == ["30107", "30999"]
    assert scraper.data["30107"] == {"name": "Maruzensky", "title": "[Sentimental Flare ♪]", "type": "Speed", "rarity": "SSR"}
    assert scraper.data["30999"]["name"] == "Heirs to the Throne" and scraper.data["30999"]["type"] == "Group"


def test_support_cards_take_a_global_name_added_after_they_were_saved(monkeypatch):
    existing = {
        "30137": {"name": "Ancestors & Guides", "title": "[Curated Title]", "type": "Group", "rarity": "SSR"},
        "30107": {"name": "Curated Name", "title": "[Sentimental Flare]", "type": "Speed", "rarity": "SSR"},
    }
    cards = [
        {"support_id": 30137, "char_name": "Ancestors & Guides", "name_en_gl": "Progenitors and Guides", "type": "group", "rarity": 3, "release_en": "2025-01-01"},
        {"support_id": 30107, "char_name": "Maruzensky", "type": "speed", "rarity": 3, "release_en": "2025-01-01"},
    ]
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: cards)
    monkeypatch.setattr(main.SupportCardCatalogScraper, "_read_existing", lambda self: existing)
    monkeypatch.setattr(main.SupportCardCatalogScraper, "save_data", lambda self: None)
    scraper = main.SupportCardCatalogScraper()
    scraper.start()
    assert scraper.data["30137"] == {"name": "Progenitors and Guides", "title": "[Curated Title]", "type": "Group", "rarity": "SSR"}
    assert scraper.data["30107"]["name"] == "Curated Name"


def test_move_renamed_events_merges_under_the_global_name():
    cards = [{"char_name": "Ancestors & Guides", "name_en_gl": "Progenitors and Guides"}, {"char_name": "Maruzensky"}]
    data = {
        "Ancestors & Guides": {"Event A": ["Old"], "Event B": ["Ancestors & Guides bond +5"]},
        "Progenitors and Guides": {"Event A": ["Curated"]},
        "Maruzensky": {"Event C": ["Speed +5"]},
    }
    main.move_renamed_events(data, cards)
    assert data == {
        "Progenitors and Guides": {"Event A": ["Curated"], "Event B": ["Progenitors and Guides bond +5"]},
        "Maruzensky": {"Event C": ["Speed +5"]},
    }


def test_move_renamed_events_keeps_a_name_another_card_still_uses():
    cards = [{"char_name": "Shared", "name_en_gl": "Official"}, {"char_name": "Shared"}]
    data = {"Shared": {"Event A": ["Speed +5"]}}
    main.move_renamed_events(data, cards)
    assert data == {"Shared": {"Event A": ["Speed +5"]}}


class _FakeResponse:
    def __init__(self, body):
        self._body = body

    def raise_for_status(self):
        pass

    def json(self):
        return self._body


def test_fetch_soup_goes_through_flaresolverr_when_configured(monkeypatch):
    calls = []

    def fake_post(url, json, timeout):
        calls.append((url, json))
        return _FakeResponse({"status": "ok", "solution": {"status": 200, "response": "<html><h3>SS Tier</h3></html>"}})

    monkeypatch.setenv("FLARESOLVERR_URL", "http://localhost:8191/")
    monkeypatch.setattr(main.requests, "post", fake_post)
    soup = main.fetch_soup("https://game8.co/page")
    assert soup.find("h3").get_text() == "SS Tier"
    assert calls[0][0] == "http://localhost:8191/v1"
    assert calls[0][1]["cmd"] == "request.get" and calls[0][1]["url"] == "https://game8.co/page"
    assert calls[0][1]["waitInSeconds"] == main.FLARESOLVERR_WAIT_SECONDS


def test_fetch_soup_raises_when_flaresolverr_page_fails(monkeypatch):
    monkeypatch.setenv("FLARESOLVERR_URL", "http://localhost:8191")
    monkeypatch.setattr(main.requests, "post", lambda url, json, timeout: _FakeResponse({"status": "ok", "solution": {"status": 403, "response": ""}}))
    monkeypatch.setattr(main.requests, "get", lambda *args, **kwargs: pytest.fail("fetched over plain HTTP"))
    with pytest.raises(requests.exceptions.HTTPError):
        main.fetch_soup("https://game8.co/page")


def test_tier_list_keeps_saved_tiers_only_on_the_bot_check_page(monkeypatch):
    saved = {"Ranked": {"community_tier": 0}, "Unranked": {"community_tier": None}}
    monkeypatch.setattr(main.SkillScraper, "_read_existing", lambda self: saved)
    pages = {"blocked": "<title>Let's confirm you are human</title>", "changed": "<title>Skill Tier List</title><h2>New layout</h2>"}
    monkeypatch.setattr(main, "fetch_soup", lambda url: main.BeautifulSoup(pages["blocked"], "lxml"))
    assert main.SkillScraper().scrape_skill_tier_list() == {"Ranked": 0}
    monkeypatch.setattr(main, "fetch_soup", lambda url: main.BeautifulSoup(pages["changed"], "lxml"))
    assert main.SkillScraper().scrape_skill_tier_list() == {}


def test_empty_source_page_is_recorded_as_a_failure():
    main._run_failures.clear()
    assert main.record_if_empty("Game8 skill tier list", {}) == {}
    assert main._run_failures == ["Game8 skill tier list: no rows parsed"]
    main._run_failures.clear()
    main.record_if_empty("Game8 skill tier list", {"Skill": 0})
    assert main._run_failures == []


def _skill(skill_id, name, cost=100, versions=None, unreleased=None):
    skill = {"id": skill_id, "name_en": name, "desc_en": name, "iconid": 10011, "cost": cost, "versions": versions or []}
    if unreleased:
        skill["unreleased"] = unreleased
    return skill


def _scrape_skills(monkeypatch, skills):
    monkeypatch.setattr(main, "fetch_gametora_manifest_data", lambda name: skills)
    monkeypatch.setattr(main, "download_image", lambda *args, **kwargs: None)
    monkeypatch.setattr(main.SkillScraper, "scrape_skill_evaluation_points", lambda self: {})
    monkeypatch.setattr(main.SkillScraper, "scrape_skill_tier_list", lambda self: {})
    monkeypatch.setattr(main.SkillScraper, "save_data", lambda self: None)
    scraper = main.SkillScraper()
    scraper.start()
    return scraper.data


@pytest.mark.parametrize("jp_first", [False, True])
def test_skill_keeps_global_id_when_a_jp_only_skill_shares_its_name(monkeypatch, jp_first):
    global_skill = [_skill(201212, "Pressure", versions=[201211]), _skill(201211, "Overwhelming Pressure", versions=[201212])]
    jp_skill = [_skill(202542, "Pressure", unreleased=["en"], versions=[202541]), _skill(202541, "Pressure Crown", unreleased=["en"], versions=[202542])]
    data = _scrape_skills(monkeypatch, jp_skill + global_skill if jp_first else global_skill + jp_skill)
    assert data["Pressure"]["id"] == 201212
    assert data["Overwhelming Pressure"]["downgrade"] == 201212
    # The JP-only id must not survive as a chain link.
    assert data["Pressure Crown"]["downgrade"] is None


@pytest.mark.parametrize("granted_first", [False, True])
def test_skill_keeps_shop_id_when_a_granted_skill_shares_its_name(monkeypatch, granted_first):
    shop_skill = [_skill(210062, "Glittering Star", versions=[210061]), _skill(210061, "Radiant Star", versions=[210062])]
    granted_skill = [_skill(100502211, "Glittering Star", cost=None)]
    data = _scrape_skills(monkeypatch, granted_skill + shop_skill if granted_first else shop_skill + granted_skill)
    assert data["Glittering Star"]["id"] == 210062
    assert data["Glittering Star"]["cost"] == 100
    assert data["Radiant Star"]["downgrade"] == 210062
