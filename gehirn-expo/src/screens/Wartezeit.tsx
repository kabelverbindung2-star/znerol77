/* Wartezeit: kommt, wenn der Kurzbefehl meldet „YouTube wird geöffnet“. */
import React, { useEffect, useRef, useState } from 'react';
import { Animated, Easing, Linking, Modal, ScrollView, StyleSheet, Text, View } from 'react-native';
import Svg, { Circle } from 'react-native-svg';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Brain from '../Brain';
import { S, SHORTCUT_NAME, appName, checkBadges, cooldownSeconds, fmtPct, isBlocked, passApp, resist, toast } from '../store';
import { Btn, success, useTheme } from '../ui';

const FACTS: [string, string][] = [
  ['Wie viele Nervenzellen hat ein Gehirn ungefähr?', 'Etwa 86 Milliarden.'],
  ['Wie viel Energie des Körpers verbraucht das Gehirn?', 'Rund 20 %, obwohl es nur ca. 2 % des Körpergewichts ausmacht.'],
  ['Was hilft dem Gedächtnis beim Lernen am meisten?', 'Schlaf. Im Schlaf wird Gelerntes gefestigt.'],
  ['Hauptstadt von Australien?', 'Canberra, nicht Sydney.'],
  ['Wie viele Knochen hat ein erwachsener Mensch?', '206.'],
  ['Was ist schneller, Licht oder Schall?', 'Licht, etwa 900.000-mal schneller.'],
  ['Größter Planet unseres Sonnensystems?', 'Jupiter.'],
  ['Warum fällt Aufhören bei kurzen Videos so schwer?', 'Jedes neue Video kann einen kleinen Belohnungs-Kick auslösen. Das Gehirn will den nächsten.'],
  ['Wie lange braucht eine neue Gewohnheit ungefähr?', 'Im Schnitt etwa zwei Monate, je nach Person sehr unterschiedlich.'],
];
const R = 52, CIRC = 2 * Math.PI * R;

export default function Wartezeit({ app, onClose }: { app: string | null; onClose: () => void }) {
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [left, setLeft] = useState(0);
  const [total, setTotal] = useState(1);
  const [ready, setReady] = useState(false);
  const [emerg, setEmerg] = useState(false);
  const [showA, setShowA] = useState(false);
  const [card, setCard] = useState<[string, string]>(FACTS[0]);
  const [blocked, setBlocked] = useState(false);
  const breath = useRef(new Animated.Value(0)).current;
  const [inhale, setInhale] = useState(true);
  const timer = useRef<ReturnType<typeof setInterval> | null>(null);

  const startCount = (sec: number) => {
    if (timer.current) clearInterval(timer.current);
    const end = Date.now() + sec * 1000;
    setTotal(sec); setLeft(sec); setReady(false);
    timer.current = setInterval(() => {
      const l = Math.max(0, Math.ceil((end - Date.now()) / 1000));
      setLeft(l);
      if (l <= 0) { if (timer.current) clearInterval(timer.current); setReady(true); success(); }
    }, 250);
  };

  useEffect(() => {
    if (!app) return;
    const pool = S.cards.length ? S.cards.map((c) => [c.q, c.a] as [string, string]) : FACTS;
    setCard(pool[Math.floor(Math.random() * pool.length)]);
    setShowA(false); setEmerg(false);
    const b = isBlocked(); setBlocked(b);
    if (!b) startCount(cooldownSeconds());
    checkBadges();
    const loop = Animated.loop(Animated.sequence([
      Animated.timing(breath, { toValue: 1, duration: 4000, easing: Easing.inOut(Easing.quad), useNativeDriver: true }),
      Animated.timing(breath, { toValue: 0, duration: 4000, easing: Easing.inOut(Easing.quad), useNativeDriver: true }),
    ]));
    loop.start();
    const bi = setInterval(() => setInhale((x) => !x), 4000);
    setInhale(true);
    return () => { loop.stop(); clearInterval(bi); if (timer.current) clearInterval(timer.current); };
  }, [app, breath]);

  if (!app) return null;
  const name = appName(app);
  const l = S.level;
  const hard = S.settings.hard;
  const counting = !blocked || emerg;

  const go = async () => {
    passApp(app);
    onClose();
    const url = 'shortcuts://run-shortcut?name=' + encodeURIComponent(SHORTCUT_NAME + ' ' + name);
    try { await Linking.openURL(url); } catch { toast('Kurzbefehle ließ sich nicht öffnen.'); }
  };
  const no = () => { if (!blocked) { resist(); checkBadges(); toast('Stark! 💪'); } onClose(); };

  const title = blocked && !emerg ? (hard ? `${name} ist gesperrt` : 'Dein Gehirn braucht Pause') : emerg ? 'Notfall-Freigabe' : 'Kurz durchatmen';
  const sub = blocked && !emerg
    ? (hard ? 'Du hast die Komplett-Sperre eingeschaltet.' : `Gehirn bei ${fmtPct(l)}, unter deiner Grenze von ${S.settings.threshold} %. Morgen gibt es +50 %.`)
    : emerg ? 'Wenn du nach 2 Minuten immer noch willst, darfst du.'
      : `Gehirn bei ${fmtPct(l)}. Jede Minute ${name} kostet 1 %.` + (!S.genau[app] ? ' Ohne Schließen-Automation zählt das Öffnen 10 Minuten.' : '');

  return (
    <Modal visible animationType="fade" onRequestClose={no}>
      <ScrollView style={{ backgroundColor: t.bg }} contentContainerStyle={{ padding: 22, paddingTop: ins.top + 16, paddingBottom: ins.bottom + 24, alignItems: 'center' }}>
        <Brain level={l} size={120} />
        <Text style={[w.title, { color: t.text }]}>{title}</Text>
        <Text style={[w.sub, { color: t.sec }]}>{sub}</Text>

        <View style={w.ringWrap}>
          <Animated.View style={[w.breath, { backgroundColor: t.blue + '22', transform: [{ scale: breath.interpolate({ inputRange: [0, 1], outputRange: [0.75, 1.15] }) }] }]} />
          <Svg width={170} height={170} viewBox="0 0 120 120" style={{ position: 'absolute' }}>
            <Circle cx={60} cy={60} r={R} stroke={t.fill} strokeWidth={8} fill="none" />
            <Circle cx={60} cy={60} r={R} stroke={blocked && !emerg ? t.red : t.blue} strokeWidth={8} fill="none" strokeLinecap="round"
              strokeDasharray={`${CIRC}`} strokeDashoffset={counting ? CIRC * (1 - left / total) : 0} transform="rotate(-90 60 60)" />
          </Svg>
          <Text style={[w.count, { color: t.text }, !counting && { fontSize: 30 }]}>{counting ? left : 'Stopp ✋'}</Text>
          {counting ? <Text style={{ color: t.sec, fontSize: 13 }}>Sekunden</Text> : null}
        </View>
        <Text style={{ color: t.sec, fontSize: 17, marginBottom: 18, height: 22 }}>{counting ? (ready ? 'Fertig. Du entscheidest.' : inhale ? 'Einatmen …' : 'Ausatmen …') : ''}</Text>

        <View style={[w.card, { backgroundColor: t.card }]}>
          <Text style={{ color: t.text, fontSize: 17, fontWeight: '600' }}>{card[0]}</Text>
          {showA ? <Text style={{ color: t.green, fontSize: 17, marginTop: 8 }}>{card[1]}</Text>
            : <Btn title="Antwort zeigen" kind="tinted" small onPress={() => setShowA(true)} style={{ marginTop: 10, alignSelf: 'flex-start' }} />}
        </View>

        <View style={{ alignSelf: 'stretch', gap: 10, marginTop: 18 }}>
          {(!blocked || (emerg && ready)) ? <Btn title={ready ? `Weiter zu ${name}` : `Weiter zu ${name} (${left})`} disabled={!ready} onPress={go} color={t.sec} kind="tinted" /> : null}
          <Btn title={blocked ? 'Okay' : 'Lieber nicht 💪'} onPress={no} color={t.green} />
          {blocked && !hard && l > 0 && !emerg ? <Btn title="Notfall: trotzdem öffnen" kind="plain" color={t.red} onPress={() => { setEmerg(true); startCount(120); }} /> : null}
        </View>
      </ScrollView>
    </Modal>
  );
}

const w = StyleSheet.create({
  title: { fontSize: 28, fontWeight: '800', marginTop: 10, textAlign: 'center' },
  sub: { fontSize: 16, marginTop: 6, textAlign: 'center', lineHeight: 22 },
  ringWrap: { width: 190, height: 190, alignItems: 'center', justifyContent: 'center', marginTop: 18, marginBottom: 6 },
  breath: { position: 'absolute', width: 190, height: 190, borderRadius: 95 },
  count: { fontSize: 46, fontWeight: '800', fontVariant: ['tabular-nums'] },
  card: { alignSelf: 'stretch', borderRadius: 18, padding: 16 },
});
