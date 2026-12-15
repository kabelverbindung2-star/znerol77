import React, { useEffect, useRef, useState } from 'react';
import { Animated, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { LinearGradient } from 'expo-linear-gradient';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Brain, { HERO_BG } from '../Brain';
import {
  BADGES, S, TALK, MOODS, appName, bestStreak, checkBadges, clamp, dayStr, fmtPct, lastDays, missionCount, missionFor, pick,
  save, stage, streak, toast, today, totalFocus, totalResist, useStore, weekSums,
} from '../store';
import { Bar, Btn, Card, Row, SectionTitle, Sheet, thump, useTheme } from '../ui';

const WD = ['So', 'Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa'];
const fmtDay = (k: string) => new Date(k + 'T12:00:00').toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' });

export default function Gehirn({ openFocus, openGuide }: { openFocus: () => void; openGuide: () => void }) {
  const s = useStore();
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const l = s.level, d = today(), stg = stage(l);
  const [speech, setSpeech] = useState<string | null>(null);
  const [detail, setDetail] = useState<{ title: string; body: React.ReactNode } | null>(null);
  const speechT = useRef<ReturnType<typeof setTimeout> | null>(null);

  // Prozent-Änderung kurz einblenden
  const prev = useRef(l);
  const deltaA = useRef(new Animated.Value(0)).current;
  const [delta, setDelta] = useState('');
  useEffect(() => {
    const diff = l - prev.current;
    if (Math.abs(diff) >= 0.5) {
      setDelta((diff > 0 ? '+' : '−') + fmtPct(Math.abs(diff)));
      deltaA.setValue(1);
      Animated.timing(deltaA, { toValue: 0, duration: 2400, useNativeDriver: true }).start();
    }
    prev.current = l;
  }, [l, deltaA]);

  useEffect(() => { checkBadges(); }, []);

  const mission = missionFor(dayStr());
  const mv = mission.v(d), mn = mission.n();
  const mOk = mission.under ? mv <= mn : mv >= mn;
  const mPct = mission.under ? clamp(100 - (mv / mn) * 100, 0, 100) : clamp((mv / mn) * 100, 0, 100);
  useEffect(() => {
    if (mOk && !mission.under && s.mToast !== dayStr()) { S.mToast = dayStr(); save(); setTimeout(() => toast(`Tagesmission geschafft! ${mission.ic}`, 3200), 400); }
  }, [mOk, mission, s.mToast]);

  const tapBrain = () => {
    thump();
    S.fun.taps = (S.fun.taps || 0) + 1; save();
    setSpeech(pick(TALK[stg]));
    if (speechT.current) clearTimeout(speechT.current);
    speechT.current = setTimeout(() => setSpeech(null), 2400);
  };

  const goal = s.settings.goal;
  const str = streak();
  const days14 = lastDays(14);
  const maxYt = Math.max(30, ...days14.map((k) => s.days[k]?.yt || 0));
  const wk = weekSums();
  const best = bestStreak();
  const okYt = !!s.seen.yt, okZu = !!s.seen.zu;
  const notExact = s.apps.filter((a) => !s.genau[a.id]).map((a) => a.name);
  const lvlColor = l >= 60 ? t.green : l >= 30 ? t.orange : t.red;
  const darkHero = stg <= 1;

  const openDay = (k: string) => {
    const r = s.days[k];
    setDetail({
      title: fmtDay(k),
      body: !r ? <Text style={{ color: t.sec, fontSize: 17 }}>An diesem Tag gibt es keine Daten.</Text> : (
        <Card>
          <Row label="Minuten in Apps" value={`${Math.round(r.yt)} Min`} />
          {Object.entries(r.apps || {}).map(([id, m]) => <Row key={id} label={`  ${appName(id)}`} value={`${Math.round(m)} Min`} />)}
          <Row label="Geöffnet" value={String(r.opens)} />
          <Row label="Widerstanden" value={String(r.resist)} />
          <Row label="Fokus-Zeit" value={`${Math.round(r.focus || 0)} Min`} />
          <Row label="Gehirn am Ende" value={fmtPct(r.end)} />
          <Row label="Tagesmission" value={missionFor(k).ic + (k < dayStr() ? '' : ' läuft')} last />
        </Card>
      ),
    });
  };

  return (
    <ScrollView style={{ flex: 1, backgroundColor: t.bg }} contentContainerStyle={{ padding: 16, paddingTop: ins.top + 8, paddingBottom: 30 }}>
      <Text style={[g.date, { color: t.sec }]}>{new Date().toLocaleDateString('de-DE', { weekday: 'long', day: 'numeric', month: 'long' }).toUpperCase()}</Text>
      <Text style={[g.h1, { color: t.text }]}>Gehirn</Text>

      <LinearGradient colors={HERO_BG[stg]} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={g.hero}>
        {speech ? <View style={g.bubble}><Text style={g.bubbleT}>{speech}</Text></View> : <View style={{ height: 34 }} />}
        <Brain level={l} size={210} onPress={tapBrain} />
        <Animated.Text style={[g.delta, { opacity: deltaA, transform: [{ translateY: deltaA.interpolate({ inputRange: [0, 1], outputRange: [-30, 0] }) }] }]}>{delta}</Animated.Text>
        <Text style={[g.level, { color: darkHero ? '#fff' : '#2b1d2e' }]}>{fmtPct(l)}</Text>
        <Text style={[g.mood, { color: darkHero ? '#fff' : '#2b1d2e' }]}>{MOODS[stg][0]}</Text>
        <Text style={[g.moodSub, { color: darkHero ? 'rgba(255,255,255,.85)' : 'rgba(43,29,46,.75)' }]}>{MOODS[stg][1]}</Text>
        <View style={{ alignSelf: 'stretch', marginTop: 14 }}><Bar pct={l} color={darkHero ? '#fff' : '#2b1d2e'} height={10} /></View>
        {str ? <Text style={[g.streak, { color: darkHero ? '#fff' : '#2b1d2e' }]}>🔥 {str} {str === 1 ? 'Tag' : 'Tage'} in Folge im Ziel</Text> : null}
      </LinearGradient>

      {!(okYt && okZu) ? (
        <Card onPress={openGuide} style={{ borderWidth: 2, borderColor: t.blue + '55' }}>
          <Text style={[g.cardTitle, { color: t.text }]}>Noch einrichten</Text>
          <Text style={{ color: t.text, fontSize: 16, marginTop: 6 }}>{okYt ? '✅' : '⚪️'} Wartezeit vor Apps</Text>
          <Text style={{ color: t.text, fontSize: 16, marginTop: 4 }}>{okZu ? '✅' : '⚪️'} Echte Minuten messen</Text>
          <Text style={{ color: t.blue, fontSize: 16, marginTop: 10, fontWeight: '600' }}>Anleitung öffnen ›</Text>
        </Card>
      ) : null}

      <SectionTitle>Heute</SectionTitle>
      <Card>
        <View style={{ flexDirection: 'row' }}>
          {[['Minuten', `${Math.round(d.yt)}`], ['Geöffnet', String(d.opens)], ['Widerstanden', String(d.resist)]].map(([k, v]) => (
            <View key={k} style={{ flex: 1, alignItems: 'center' }}>
              <Text style={{ color: t.text, fontSize: 28, fontWeight: '700' }}>{v}</Text>
              <Text style={{ color: t.sec, fontSize: 13 }}>{k}</Text>
            </View>
          ))}
        </View>
        <View style={{ marginTop: 16, marginBottom: 6, flexDirection: 'row', justifyContent: 'space-between' }}>
          <Text style={{ color: t.text, fontSize: 15 }}>Tagesziel</Text>
          <Text style={{ color: t.sec, fontSize: 15 }}>{Math.round(d.yt)} von {goal} Min</Text>
        </View>
        <Bar pct={goal ? (d.yt / goal) * 100 : 100} color={d.yt > goal ? t.red : t.green} />
        {s.apps.length > 1 || (d.apps && Object.keys(d.apps).length) ? (
          <View style={{ marginTop: 10 }}>
            {s.apps.map((a, i) => <Row key={a.id} label={a.name} value={`${Math.round(d.apps?.[a.id] || 0)} Min`} last={i === s.apps.length - 1} />)}
          </View>
        ) : null}
        {okYt && notExact.length ? <Text style={{ color: t.sec, fontSize: 13, marginTop: 10 }}>Noch keine genaue Messung für {notExact.join(', ')}: dort zählt jedes Öffnen pauschal 10 Minuten.</Text> : null}
      </Card>

      <Card onPress={() => setDetail({ title: 'Tagesmission', body: (
        <>
          <Text style={{ color: t.text, fontSize: 17, marginBottom: 12 }}>{mission.t()}</Text>
          <Text style={{ color: t.sec, fontSize: 15, marginBottom: 12 }}>Jeden Tag gibt es eine neue Mission. Sie ändert nichts an deinen Prozenten, aber für geschaffte Missionen gibt es Abzeichen.</Text>
          <Card><Row label="Geschafft insgesamt" value={String(missionCount())} last /></Card>
        </>
      ) })}>
        <View style={{ flexDirection: 'row', alignItems: 'center' }}>
          <Text style={{ fontSize: 30, marginRight: 12 }}>{mission.ic}</Text>
          <View style={{ flex: 1 }}>
            <Text style={{ color: t.sec, fontSize: 13, fontWeight: '600' }}>TAGESMISSION{missionCount() ? ` · ${missionCount()} GESCHAFFT` : ''}</Text>
            <Text style={{ color: t.text, fontSize: 16, marginTop: 2 }}>{mission.t()}</Text>
          </View>
        </View>
        <View style={{ marginTop: 12 }}><Bar pct={mPct} color={mOk ? t.green : mission.under ? t.red : t.blue} /></View>
        <Text style={{ color: t.sec, fontSize: 13, marginTop: 6 }}>
          {mission.under
            ? (mOk ? `Läuft gut: ${Math.round(mv)} von ${mn} Min. Zählt um Mitternacht.` : `Leider drüber (${Math.round(mv)} Min). Morgen gibt es eine neue Mission.`)
            : (mOk ? 'Geschafft! 🎉' : `${Math.round(mv)} von ${mn}${mission.id.startsWith('focus') ? ' Min' : ''}`)}
        </Text>
      </Card>

      <Card onPress={openFocus}>
        <View style={{ flexDirection: 'row', alignItems: 'center' }}>
          <Text style={{ fontSize: 30, marginRight: 12 }}>🎧</Text>
          <View style={{ flex: 1 }}>
            <Text style={[g.cardTitle, { color: t.text }]}>{s.focusRun ? 'Fokus läuft …' : 'Fokus-Zeit starten'}</Text>
            <Text style={{ color: t.sec, fontSize: 14 }}>Handy weglegen, Gehirn freut sich.{totalFocus() ? ` Insgesamt ${Math.round(totalFocus())} Min.` : ''}</Text>
          </View>
          <Text style={{ color: t.sec, fontSize: 22 }}>›</Text>
        </View>
      </Card>

      <SectionTitle>Letzte 14 Tage</SectionTitle>
      <Card>
        <View style={{ flexDirection: 'row', height: 150, alignItems: 'flex-end' }}>
          {days14.map((k, i) => {
            const r = s.days[k]; const yt = r ? Math.round(r.yt) : 0;
            const isToday = i === 13;
            return (
              <Pressable key={k} onPress={() => openDay(k)} style={{ flex: 1, alignItems: 'center', height: '100%', justifyContent: 'flex-end' }}>
                {yt ? <Text style={{ color: t.sec, fontSize: 9 }}>{yt}</Text> : null}
                <View style={{ width: '62%', height: `${(yt / maxYt) * 72}%`, minHeight: r ? 3 : 0, borderRadius: 4, backgroundColor: yt > goal ? t.red : isToday ? t.blue : t.blue + '88' }} />
                <Text style={{ color: isToday ? t.blue : t.sec, fontSize: 10, marginTop: 4, fontWeight: isToday ? '700' : '400' }}>{isToday ? 'Heute' : WD[new Date(k + 'T12:00:00').getDay()]}</Text>
              </Pressable>
            );
          })}
        </View>
        <Text style={{ color: t.sec, fontSize: 12, marginTop: 8 }}>Minuten in gezählten Apps. Rot = über dem Tagesziel. Tippe auf einen Tag.</Text>
      </Card>

      <SectionTitle>Statistik</SectionTitle>
      <Card>
        <Row label="Ø pro Tag (7 Tage)" value={`${wk.avg} Min`} />
        <Row label="Diese Woche" right={<Text style={{ fontSize: 17, color: !wk.has || wk.diff === 0 ? t.sec : wk.diff < 0 ? t.green : t.red }}>{!wk.has ? 'noch keine Daten' : wk.diff === 0 ? 'gleich' : wk.diff < 0 ? `${-wk.diff} Min weniger 👍` : `${wk.diff} Min mehr`}</Text>} />
        <Row label="Beste Serie" value={`${best} ${best === 1 ? 'Tag' : 'Tage'}`} />
        <Row label="Widerstanden insgesamt" value={String(totalResist())} last />
      </Card>

      <SectionTitle right={`${Object.keys(s.badges).length} von ${BADGES.length}`}>Abzeichen</SectionTitle>
      <View style={g.badges}>
        {BADGES.map(([id, ico, name, desc]) => {
          const on = !!s.badges[id];
          return (
            <Pressable key={id} onPress={() => setDetail({ title: `${ico} ${name}`, body: (
              <>
                <Text style={{ color: t.text, fontSize: 17 }}>{desc}</Text>
                <Text style={{ color: t.sec, fontSize: 15, marginTop: 10 }}>{on ? `Freigeschaltet am ${new Date(s.badges[id]).toLocaleDateString('de-DE')}.` : 'Noch nicht freigeschaltet.'}</Text>
              </>
            ) })} style={[g.badge, { backgroundColor: t.card, opacity: on ? 1 : 0.45 }]}>
              <Text style={{ fontSize: 30 }}>{on ? ico : '🔒'}</Text>
              <Text style={{ color: t.text, fontSize: 12, textAlign: 'center', marginTop: 4 }} numberOfLines={2}>{name}</Text>
            </Pressable>
          );
        })}
      </View>

      <Sheet visible={!!detail} title={detail?.title || ''} onClose={() => setDetail(null)}>{detail?.body}</Sheet>
    </ScrollView>
  );
}

const g = StyleSheet.create({
  date: { fontSize: 13, fontWeight: '600', marginTop: 4 },
  h1: { fontSize: 34, fontWeight: '800', marginBottom: 12 },
  hero: { borderRadius: 26, padding: 18, alignItems: 'center', marginBottom: 14, overflow: 'hidden' },
  bubble: { backgroundColor: '#fff', borderRadius: 16, paddingHorizontal: 14, paddingVertical: 7, minHeight: 34, maxWidth: '90%' },
  bubbleT: { color: '#2b1d2e', fontSize: 15, fontWeight: '600' },
  delta: { position: 'absolute', top: 70, right: 24, fontSize: 22, fontWeight: '800', color: '#fff', textShadowColor: 'rgba(0,0,0,.35)', textShadowRadius: 6 },
  level: { fontSize: 52, fontWeight: '800', marginTop: 4, fontVariant: ['tabular-nums'] },
  mood: { fontSize: 22, fontWeight: '700' },
  moodSub: { fontSize: 15, marginTop: 2, textAlign: 'center' },
  streak: { fontSize: 14, fontWeight: '600', marginTop: 10 },
  cardTitle: { fontSize: 17, fontWeight: '700' },
  badges: { flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'space-between' },
  badge: { width: '31.5%', borderRadius: 16, paddingVertical: 14, paddingHorizontal: 6, alignItems: 'center', marginBottom: 10 },
});
