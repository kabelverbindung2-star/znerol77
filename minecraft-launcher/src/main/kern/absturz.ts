/**
 * Liest das Protokoll nach einem Absturz und sagt in einfachen Worten, was wahrscheinlich los war.
 * Gibt null zurück, wenn nichts Bekanntes gefunden wurde.
 */
export function absturzGrund(zeilen: string[], ramMb: number): string | null {
  const text = zeilen.join('\n')
  if (/OutOfMemoryError|Could not reserve enough space|Java heap space/.test(text)) {
    return `Minecraft hatte zu wenig Arbeitsspeicher (gerade ${Math.round(ramMb / 1024)} GB). Gib ihm unter Einstellungen mehr.`
  }
  // Fabric: Mod fehlt oder passt nicht
  // z. B. "Mod 'Xaero's Minimap' (xaerominimap) 25.0 requires version 1.0 or later of 'Fabric API' (fabric-api), which is missing!"
  const fehlt = /Mod '(.+?)' \([\w.-]+\)[^\n]*? requires [^\n]*?of '?(.+?)'?(?: \([\w.-]+\))?, which is/.exec(text)
  if (fehlt) {
    return `Der Mod „${fehlt[1]}“ braucht „${fehlt[2]}“, und das fehlt oder passt nicht. Installiere es unter Mods oder schalte „${fehlt[1]}“ aus.`
  }
  const inkompatibel = /Incompatible mods? found!?[\s\S]{0,400}?Mod '([^']+)'/.exec(text) ?? /Mod '([^']+)' \([^)]+\)[^\n]*is incompatible/.exec(text)
  if (inkompatibel) {
    return `Der Mod „${inkompatibel[1]}“ passt nicht zu dieser Minecraft-Version oder zu einem anderen Mod. Schalte ihn unter Mods aus.`
  }
  const doppelt = /Duplicate (?:mods?|mod ids?)[\s\S]{0,200}?'?([\w-]+)'?/i.exec(text)
  if (doppelt) {
    return `Ein Mod ist doppelt im Mods-Ordner („${doppelt[1]}“). Lösch eine der beiden Dateien.`
  }
  const mixin = /Mixin apply(?: for mod ([\w-]+))? failed|from mod ([\w-]+)[^\n]*(?:InvalidInjection|MixinApplyError)/.exec(text)
  if (mixin) {
    const mod = mixin[1] ?? mixin[2]
    return mod
      ? `Der Mod „${mod}“ passt nicht zu dieser Version (Mixin-Fehler). Schalte ihn unter Mods aus oder hol ein Update.`
      : 'Ein Mod passt nicht zu dieser Version (Mixin-Fehler). Schalte zuletzt installierte Mods aus.'
  }
  if (/GLFW error|No OpenGL context|Pixel format not accelerated|OpenGL 3\.2/.test(text)) {
    return 'Die Grafikkarte oder ihr Treiber macht Probleme. Installiere den neuesten Grafiktreiber (AMD: Adrenalin).'
  }
  if (/UnsupportedClassVersionError/.test(text)) {
    return 'Ein Mod braucht eine andere Java-Version. Wahrscheinlich ist er für eine andere Minecraft-Version gemacht.'
  }
  return null
}

/** Spielzeit in Worten, z. B. „3 Std 12 Min“. */
export function dauerText(minuten: number): string {
  const m = Math.max(0, Math.round(minuten))
  if (m < 60) {
    return `${m} Min`
  }
  const h = Math.floor(m / 60)
  return m % 60 ? `${h} Std ${m % 60} Min` : `${h} Std`
}
