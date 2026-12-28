"""Liest Knöpfe, Links und Felder direkt aus Windows (UI Automation)."""
from dataclasses import dataclass

TYPES = {50000: "Knopf", 50002: "Kästchen", 50003: "Auswahlliste", 50004: "Textfeld", 50005: "Link",
         50007: "Listeneintrag", 50011: "Menüpunkt", 50013: "Option", 50019: "Tab", 50024: "Baumeintrag",
         50030: "Dokument", 50031: "Knopf"}
RECT, TYPE, NAME, PASSWORD, OFFSCREEN = 30001, 30003, 30005, 30019, 30022
LIMIT = 150


@dataclass
class Element:
    name: str
    kind: str
    x: int
    y: int
    password: bool = False


def _uia():
    import comtypes
    import comtypes.client
    comtypes.CoInitialize()  # jeder Aufruf kommt aus einem eigenen Thread
    comtypes.client.GetModule("UIAutomationCore.dll")
    from comtypes.gen import UIAutomationClient as api
    return api, comtypes.client.CreateObject("{ff48dba4-60ef-4201-aa87-54103eef594e}",
                                             interface=api.IUIAutomation)


def _element(e) -> Element:
    r = e.CurrentBoundingRectangle
    return Element((e.CurrentName or "").strip()[:120], TYPES.get(e.CurrentControlType, "Element"),
                   (r.left + r.right) // 2, (r.top + r.bottom) // 2, bool(e.CurrentIsPassword))


def at(x: int, y: int) -> Element | None:
    try:
        api, uia = _uia()
        e = uia.ElementFromPoint(api.tagPOINT(x, y))
        found = _element(e)
        # Oft trifft man nur die Beschriftung, der Knopf steckt eine Ebene darüber.
        walker = uia.ControlViewWalker
        for _ in range(3):
            if found.kind != "Element" or not e:
                break
            e = walker.GetParentElement(e)
            if e and e.CurrentControlType in TYPES and e.CurrentControlType != 50030:
                parent = _element(e)
                parent.name = parent.name or found.name
                return parent
        return found
    except Exception:  # manche Programme geben nichts preis
        return None


def focused() -> Element | None:
    try:
        return _element(_uia()[1].GetFocusedElement())
    except Exception:
        return None


def in_window(hwnd) -> list[Element]:
    api, uia = _uia()
    cache = uia.CreateCacheRequest()
    for prop in (RECT, TYPE, NAME, PASSWORD):
        cache.AddProperty(prop)
    visible = uia.CreatePropertyCondition(OFFSCREEN, False)
    items = uia.ElementFromHandle(hwnd).FindAllBuildCache(api.TreeScope_Descendants, visible, cache)
    found = []
    for i in range(items.Length):
        e = items.GetElement(i)
        kind, r = TYPES.get(e.CachedControlType), e.CachedBoundingRectangle
        name = (e.CachedName or "").strip()[:120]
        if kind and r.right > r.left and r.bottom > r.top and (name or kind == "Textfeld"):
            found.append(Element(name, kind, (r.left + r.right) // 2, (r.top + r.bottom) // 2,
                                 bool(e.CachedIsPassword)))
            if len(found) >= LIMIT:
                break
    return found
