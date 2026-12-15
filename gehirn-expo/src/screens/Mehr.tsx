import React, { useState } from 'react';
import { Alert, Pressable, ScrollView, StyleSheet, Switch, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import * as Clipboard from 'expo-clipboard';
import * as Linking from 'expo-linking';
import { S, SHORTCUT_NAME, appName, clamp, save, setSetting, settingShown, slug, toast, useStore } from '../store';
import { meta, saveMeta } from '../chat';
import { clearChat } from './Chat';
import { Btn, Card, Input, Row, SectionTitle, Sheet, tap, useTheme } from '../ui';

export const linkAuf = (id: string) => Linking.createURL('auf', { queryParams: { app: id } });
export const linkZu = (id: string) => Linking.createURL('zu', { queryParams: { app: id } });

export default function Mehr({ openGuide, testWait }: { openGuide: () => void; testWait: (app: string) => void }) {
  const s = useStore();
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [edit, setEdit] = useState<null | 'goal' | 'threshold' | 'cooldown'>(null);
  const [val, setVal] = useState('');
  const [newApp, setNewApp] = useState('');
  const [q, setQ] = useState(''); const [a, setA] = useState('');
  const [chatSet, setChatSet] = useState(false);
  const [, force] = useState(0);

  const pend = (k: string) => (k in s.pending ? ' (ab morgen)' : '');
  const NUM = {
    goal: { label: 'Tagesziel (Minuten)', lo: 0, hi: 600, stricterIfLower: true, help: 'So viele Minuten in gezählten Apps sind okay. Weniger: gilt sofort. Mehr: erst ab morgen.' },
    threshold: { label: 'Sperr-Grenze (%)', lo: 0, hi: 100, stricterIfLower: false, help: 'Unter dieser Grenze gibt es keinen „Weiter“-Knopf mehr. Höher: sofort. Niedriger: ab morgen.' },
    cooldown: { label: 'Wartezeit (Sekunden)', lo: 3, hi: 300, stricterIfLower: false, help: 'Grund-Wartezeit. Je matschiger das Gehirn, desto länger wird sie automatisch. Länger: sofort. Kürzer: ab morgen.' },
  } as const;

  const saveNum = () => {
    if (!edit) return;
    const c = NUM[edit]; const raw = Number(val.replace(',', '.'));
    if (!isFinite(raw) || val.trim() === '') { setEdit(null); return; }
    const v = clamp(Math.round(raw), c.lo, c.hi);
    setSetting(edit, v, c.stricterIfLower ? v <= S.settings[edit] : v >= S.settings[edit]);
    setEdit(null);
  };

  return (
    <ScrollView style={{ flex: 1, backgroundColor: t.bg }} contentContainerStyle={{ padding: 16, paddingTop: ins.top + 8, paddingBottom: 30 }} keyboardShouldPersistTaps="handled">
      <Text style={[x.h1, { color: t.text }]}>Mehr</Text>

      <Card onPress={openGuide} style={{ flexDirection: 'row', alignItems: 'center' }}>
        <Text style={{ fontSize: 30, marginRight: 12 }}>⚡️</Text>
        <View style={{ flex: 1 }}>
          <Text style={{ color: t.text, fontSize: 17, fontWeight: '700' }}>Kurzbefehle einrichten</Text>
          <Text style={{ color: t.sec, fontSize: 14 }}>Damit die Wartezeit vor YouTube & Co. kommt.</Text>
        </View>
        <Text style={{ color: t.sec, fontSize: 22 }}>›</Text>
      </Card>

      <SectionTitle>Regeln</SectionTitle>
      <Card style={{ paddingVertical: 4 }}>
        {(['goal', 'threshold', 'cooldown'] as const).map((k) => (
          <Row key={k} label={NUM[k].label} value={`${settingShown(k)}${pend(k)}`} onPress={() => { setVal(String(settingShown(k))); setEdit(k); }} />
        ))}
        <Row label="Alle Apps komplett sperren" last right={
          <Switch value={settingShown('hard')} onValueChange={(v) => setSetting('hard', v, v)} />
        } />
      </Card>
      <Text style={[x.foot, { color: t.sec }]}>Strenger wird sofort aktiv, lockerer erst ab morgen. So kann man nicht schummeln. Fest eingebaut: 1 Minute = −1 %, jeder neue Tag +50 % (höchstens 100 %).</Text>

      <SectionTitle>Gezählte Apps</SectionTitle>
      <Card style={{ paddingVertical: 4 }}>
        {s.apps.map((ap, i) => (
          <Row key={ap.id} label={ap.name + (s.pending.removeApps?.includes(ap.id) ? ' (fliegt morgen raus)' : '')} last={i === s.apps.length - 1} right={
            s.apps.length > 1 && !s.pending.removeApps?.includes(ap.id) ? (
              <Pressable hitSlop={8} onPress={() => Alert.alert(`${ap.name} entfernen?`, 'Die App wird dann ab morgen nicht mehr gezählt.', [
                { text: 'Abbrechen', style: 'cancel' },
                { text: 'Ab morgen entfernen', style: 'destructive', onPress: () => { S.pending.removeApps = [...(S.pending.removeApps || []), ap.id]; save(); toast('Wird ab morgen entfernt'); } },
              ])}><Text style={{ color: t.red, fontSize: 16 }}>Entfernen</Text></Pressable>
            ) : <Text style={{ color: t.sec }}>{s.genau[ap.id] ? 'genau gemessen' : 'pauschal'}</Text>
          } />
        ))}
      </Card>
      <View style={{ flexDirection: 'row', gap: 8, marginBottom: 6 }}>
        <Input value={newApp} onChangeText={setNewApp} placeholder="z. B. Brawl Stars" style={{ flex: 1 }} />
        <Btn title="Dazu" small onPress={() => {
          const n = newApp.trim(); if (!n) return toast('Namen der App eintragen');
          const id = slug(n); if (S.apps.some((p) => p.id === id)) return toast('Die App ist schon drin');
          S.apps.push({ id, name: n.slice(0, 30) }); save(); setNewApp(''); toast(`${n} dazu. Jetzt die Kurzbefehle dafür einrichten.`, 3500);
        }} />
      </View>
      <Btn title="Wartezeit testen" kind="tinted" small style={{ alignSelf: 'flex-start', marginBottom: 8 }} onPress={() => testWait(s.apps[0]?.id || 'youtube')} />

      <SectionTitle>Eigene Quizkarten</SectionTitle>
      <Text style={[x.foot, { color: t.sec, marginTop: 0 }]}>Statt der Gehirn-Fakten zeigt die Wartezeit dann deine Fragen, z. B. Vokabeln.</Text>
      {s.cards.length ? (
        <Card style={{ paddingVertical: 4 }}>
          {s.cards.map((c, i) => (
            <Row key={i} label={`${c.q} · ${c.a}`} last={i === s.cards.length - 1} right={
              <Pressable hitSlop={8} onPress={() => { S.cards.splice(i, 1); save(); }}><Text style={{ color: t.red }}>Löschen</Text></Pressable>
            } />
          ))}
        </Card>
      ) : null}
      <Input value={q} onChangeText={setQ} placeholder="Frage (z. B. dog)" style={{ marginBottom: 8 }} />
      <View style={{ flexDirection: 'row', gap: 8 }}>
        <Input value={a} onChangeText={setA} placeholder="Antwort (z. B. Hund)" style={{ flex: 1 }} />
        <Btn title="Dazu" small onPress={() => { if (!q.trim() || !a.trim()) return toast('Frage und Antwort ausfüllen'); S.cards.push({ q: q.trim(), a: a.trim() }); save(); setQ(''); setA(''); }} />
      </View>

      <SectionTitle>Chatyashhehi</SectionTitle>
      <Card style={{ paddingVertical: 4 }}>
        <Row label="Online-KI (gratis)" right={<Switch value={meta.ki === 'fast'} onValueChange={(v) => { meta.ki = v ? 'fast' : 'off'; saveMeta(); force((n) => n + 1); }} />} />
        <Row label="Chat speichern" right={<Switch value={!meta.noSave} onValueChange={(v) => { meta.noSave = !v; saveMeta(); if (!v) clearChat(); force((n) => n + 1); }} />} />
        <Row label="Charakter der KI" value={meta.persona.name || 'Standard'} onPress={() => setChatSet(true)} last />
      </Card>
      <Text style={[x.foot, { color: t.sec }]}>Online-KI: Deine Nachrichten gehen an den Gratis-Dienst Pollinations (ohne Konto). Der erlaubt ungefähr eine Antwort alle 45 Sekunden. Aus = nur Spaß-Antworten, Rechnen und Wikipedia. „Chat speichern“ aus: Der Chat ist weg, sobald du die App länger als 1 Minute verlässt.</Text>

      <SectionTitle>Über</SectionTitle>
      <Card style={{ paddingVertical: 4 }}>
        <Row label="Version" value="Expo 1.0" />
        <Row label="Daten" value="nur auf diesem iPhone" last />
      </Card>
      <Text style={[x.foot, { color: t.sec }]}>Alles liegt in Expo Go auf deinem iPhone. Wenn du Expo Go löschst, ist alles weg (auch die Mappe).</Text>

      <Sheet visible={!!edit} title={edit ? NUM[edit].label : ''} onClose={saveNum}>
        {edit ? (
          <>
            <Input value={val} onChangeText={setVal} keyboardType="number-pad" autoFocus onSubmitEditing={saveNum} style={{ fontSize: 28, textAlign: 'center' }} />
            <Text style={[x.foot, { color: t.sec }]}>{NUM[edit].help}</Text>
            <Btn title="Speichern" onPress={saveNum} style={{ marginTop: 8 }} />
          </>
        ) : null}
      </Sheet>

      <Sheet visible={chatSet} title="Charakter der KI" onClose={() => { saveMeta(); setChatSet(false); force((n) => n + 1); }}>
        <Text style={[x.lbl, { color: t.sec }]}>NAME</Text>
        <Input defaultValue={meta.persona.name} onChangeText={(v) => (meta.persona.name = v.slice(0, 30))} placeholder="Chatyashhehi" />
        <Text style={[x.lbl, { color: t.sec }]}>WIE SOLL SIE SEIN?</Text>
        <Input defaultValue={meta.persona.text} onChangeText={(v) => (meta.persona.text = v.slice(0, 600))} multiline placeholder="z. B. Du redest wie ein Pirat und erklärst alles mit Beispielen." style={{ minHeight: 110, textAlignVertical: 'top' }} />
        <Text style={[x.lbl, { color: t.sec }]}>ANTWORT-LÄNGE</Text>
        <View style={{ flexDirection: 'row', gap: 8 }}>
          {([['', 'Normal'], ['kurz', 'Kurz'], ['mittel', 'Mittel'], ['lang', 'Lang']] as const).map(([k, l]) => (
            <Pressable key={k} onPress={() => { tap(); meta.persona.len = k; force((n) => n + 1); }} style={[x.chip, { backgroundColor: meta.persona.len === k ? t.blue : t.fill }]}>
              <Text style={{ color: meta.persona.len === k ? '#fff' : t.text, fontWeight: '600' }}>{l}</Text>
            </Pressable>
          ))}
        </View>
        <Text style={[x.foot, { color: t.sec }]}>Fest eingebaut bleibt nur: jugendfrei und ehrlich, wenn sie etwas nicht weiß.</Text>
      </Sheet>
    </ScrollView>
  );
}

/* ---------- Anleitung für die Kurzbefehle ---------- */
export function Anleitung({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const s = useStore();
  const t = useTheme();
  const [app, setApp] = useState(s.apps[0]?.id || 'youtube');
  const name = appName(app);
  const auf = linkAuf(app), zu = linkZu(app);
  const file = `gehirn-${app}.txt`;
  const sc = `${SHORTCUT_NAME} ${name}`;
  const Code = ({ v }: { v: string }) => (
    <Pressable onPress={async () => { tap(); await Clipboard.setStringAsync(v); toast('Kopiert ✓'); }} style={[x.code, { backgroundColor: t.fill }]}>
      <Text style={{ color: t.text, fontFamily: 'Menlo', fontSize: 13 }}>{v}</Text>
      <Text style={{ color: t.blue, fontSize: 12, marginTop: 2 }}>Tippen zum Kopieren</Text>
    </Pressable>
  );
  const B = ({ c }: { c: string }) => <Text style={{ fontWeight: '700' }}>{c}</Text>;
  const Step = ({ n, title, children }: { n: string; title: string; children: React.ReactNode }) => (
    <Card>
      <Text style={{ color: t.text, fontSize: 19, fontWeight: '800', marginBottom: 8 }}>{n}. {title}</Text>
      <Text style={{ color: t.text, fontSize: 16, lineHeight: 24 }}>{children}</Text>
    </Card>
  );
  const isExpoGo = auf.startsWith('exp://');
  return (
    <Sheet visible={visible} title="Kurzbefehle einrichten" onClose={onClose}>
      <Text style={{ color: t.sec, fontSize: 15, marginBottom: 12 }}>Dauert etwa 10 Minuten pro App. Die Knöpfe können auf deinem iPhone minimal anders heißen.</Text>
      {isExpoGo ? (
        <Card style={{ backgroundColor: t.orange + '22' }}>
          <Text style={{ color: t.text, fontSize: 15, lineHeight: 21 }}>
            ⚠️ Wichtig: Die Links unten zeigen auf deinen Computer ({auf.split('/--/')[0].replace('exp://', '')}). Die Wartezeit klappt nur, solange dort „npx expo start“ läuft und Handy und Computer im selben WLAN sind. Ändert sich die Adresse, musst du die Links in den Automationen neu einfügen. Die App sagt dir Bescheid.
          </Text>
        </Card>
      ) : null}
      <Text style={{ color: t.sec, fontSize: 13, fontWeight: '600', marginBottom: 8 }}>FÜR WELCHE APP?</Text>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginBottom: 14 }}>
        {s.apps.map((p) => (
          <Pressable key={p.id} onPress={() => { tap(); setApp(p.id); }} style={[x.chip, { backgroundColor: p.id === app ? t.blue : t.fill }]}>
            <Text style={{ color: p.id === app ? '#fff' : t.text, fontWeight: '600' }}>{p.name}</Text>
          </Pressable>
        ))}
      </View>

      <Step n="1" title={`Kurzbefehl „${sc}“`}>
        Den braucht die Wartezeit, damit {name} nach dem Warten aufgeht, ohne dass die Wartezeit sofort wieder kommt.{'\n'}
        • App <B c="Kurzbefehle" /> › unten <B c="Kurzbefehle" /> › oben <B c="+" />.{'\n'}
        • Oben den Namen antippen und genau so nennen:
      </Step>
      <Code v={sc} />
      <Card>
        <Text style={{ color: t.text, fontSize: 16, lineHeight: 24 }}>
          • Aktion <B c="Text" />, hineinschreiben: <B c="frei" />{'\n'}
          • Aktion <B c="Datei sichern" />: „Fragen, wo gesichert werden soll“ <B c="aus" />, Unterpfad <B c={file} />, Überschreiben <B c="an" />.{'\n'}
          • Aktion <B c="App öffnen" /> › {name} wählen. Fertig.
        </Text>
      </Card>

      <Step n="2" title={`Automation: Wartezeit vor ${name}`}>
        • Kurzbefehle › <B c="Automation" /> › <B c="+" /> › <B c="App" /> › {name} › <B c="Wird geöffnet" /> › <B c="Sofort ausführen" /> › <B c="Neuer leerer Kurzbefehl" />.{'\n'}
        • <B c="Datei abrufen" />: Ordner Kurzbefehle, Pfad <B c={file} />, „Fehler, wenn nicht gefunden“ <B c="aus" />.{'\n'}
        • <B c="Wenn" /> Datei <B c="ist" /> frei:{'\n'}
        {'   '}→ <B c="Text" /> läuft › <B c="Datei sichern" /> (wie oben).{'\n'}
        • Unter <B c="Sonst" />: <B c="URL öffnen" /> mit diesem Link:
      </Step>
      <Code v={auf} />

      <Step n="3" title="Echte Minuten messen (wichtig)">
        Ohne diesen Schritt zählt jedes Öffnen pauschal 10 Minuten.{'\n'}
        • Neue Automation › App › {name} › nur <B c="Wird geschlossen" /> › Sofort ausführen.{'\n'}
        • <B c="Datei abrufen" /> ({file}, Fehler aus) › <B c="Wenn" /> ist läuft:{'\n'}
        {'   '}→ <B c="Text" /> zu › <B c="Datei sichern" /> › <B c="URL öffnen" /> mit:
      </Step>
      <Code v={zu} />

      <Step n="4" title="Testen">
        Öffne {name}. Expo Go sollte aufgehen und die Wartezeit zeigen. Nach „Weiter“ fragt iOS evtl. einmal, ob Kurzbefehle geöffnet werden darf: <B c="Öffnen" />. Klappt etwas, hakt die App es im Gehirn-Tab ab.
      </Step>
      <Text style={[x.foot, { color: t.sec }]}>Ehrlich gesagt: Automationen kannst du jederzeit selbst ausschalten. Die Wartezeit ist eine Bremse für dich, kein Tresor. Shorts einzeln sperren geht leider nicht.</Text>
    </Sheet>
  );
}

const x = StyleSheet.create({
  h1: { fontSize: 34, fontWeight: '800', marginBottom: 12, marginTop: 4 },
  foot: { fontSize: 13, marginTop: -6, marginBottom: 14, marginHorizontal: 4, lineHeight: 18 },
  lbl: { fontSize: 13, fontWeight: '600', marginTop: 16, marginBottom: 6, marginLeft: 4 },
  chip: { paddingHorizontal: 14, paddingVertical: 8, borderRadius: 16 },
  code: { borderRadius: 12, padding: 12, marginTop: -6, marginBottom: 14 },
});
