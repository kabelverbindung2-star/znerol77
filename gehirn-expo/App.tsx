import React, { useEffect, useRef, useState } from 'react';
import { Animated, AppState, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, useSafeAreaInsets } from 'react-native-safe-area-context';
import { StatusBar } from 'expo-status-bar';
import * as Linking from 'expo-linking';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { S, appClosed, checkBadges, focusFinishIfDone, loadState, onToast, registerOpen, rollover, toast } from './src/store';
import { loadMeta, meta } from './src/chat';
import * as M from './src/mappe';
import Gehirn from './src/screens/Gehirn';
import Chat, { chatBusy, clearChat, loadChatLog } from './src/screens/Chat';
import Mappe from './src/screens/Mappe';
import Mehr, { Anleitung } from './src/screens/Mehr';
import Wartezeit from './src/screens/Wartezeit';
import Fokus from './src/screens/Fokus';
import { tap, useTheme } from './src/ui';

type Tab = 'gehirn' | 'chat' | 'mappe' | 'mehr';
const TABS: [Tab, string, string][] = [['gehirn', '🧠', 'Gehirn'], ['chat', '💬', 'Chat'], ['mappe', '📁', 'Mappe'], ['mehr', '⚙️', 'Mehr']];

export default function App() {
  return (
    <SafeAreaProvider>
      <Main />
    </SafeAreaProvider>
  );
}

function Main() {
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [ready, setReady] = useState(false);
  const [tab, setTab] = useState<Tab>('gehirn');
  const [wait, setWait] = useState<string | null>(null);
  const [focus, setFocus] = useState(false);
  const [guide, setGuide] = useState(false);
  const [cover, setCover] = useState(false);
  const [msg, setMsg] = useState('');
  const toastA = useRef(new Animated.Value(0)).current;
  const toastT = useRef<ReturnType<typeof setTimeout> | null>(null);
  const awayAt = useRef(0);

  /* Hinweise unten */
  useEffect(() => {
    onToast((m, ms) => {
      setMsg(m);
      Animated.timing(toastA, { toValue: 1, duration: 180, useNativeDriver: true }).start();
      if (toastT.current) clearTimeout(toastT.current);
      toastT.current = setTimeout(() => Animated.timing(toastA, { toValue: 0, duration: 250, useNativeDriver: true }).start(), ms);
    });
    return () => onToast(null);
  }, [toastA]);

  /* Links vom Kurzbefehl: …/--/auf?app=youtube und …/--/zu?app=youtube */
  const handleUrl = (url: string | null) => {
    if (!url) return;
    const { path, queryParams } = Linking.parse(url);
    const app = String(queryParams?.app || 'youtube').toLowerCase();
    const p = (path || '').replace(/^\/+|\/+$/g, '');
    if (p === 'auf' || p === 'wartezeit') { rollover(); registerOpen(app); setTab('gehirn'); setWait(app); }
    else if (p === 'zu') { rollover(); const r = appClosed(app); setTab('gehirn'); checkBadges(); if (r) setTimeout(() => toast(r, 4000), 300); }
  };

  useEffect(() => {
    (async () => {
      await Promise.all([loadState(), loadMeta()]);
      await loadChatLog();
      setReady(true);
      handleUrl(await Linking.getInitialURL());
      // Hat sich die Adresse des Computers geändert? Dann stimmen die Links in den Automationen nicht mehr.
      const base = Linking.createURL('');
      const old = await AsyncStorage.getItem('link.base');
      if (old && old !== base && S.seen.yt) setTimeout(() => toast('Die Adresse hat sich geändert. Bitte die Links in den Kurzbefehl-Automationen neu einfügen (Mehr › Kurzbefehle).', 7000), 1500);
      AsyncStorage.setItem('link.base', base).catch(() => {});
      if (S.focusRun) setFocus(true);
    })();
    const sub = Linking.addEventListener('url', (e) => handleUrl(e.url));
    return () => sub.remove();
  }, []);

  /* App verlassen / zurück */
  useEffect(() => {
    const sub = AppState.addEventListener('change', (st) => {
      if (st === 'active') {
        setCover(false);
        rollover();
        if (meta.noSave && awayAt.current && Date.now() - awayAt.current > 60000 && !chatBusy()) clearChat();
        awayAt.current = 0;
        if (S.focusRun) { focusFinishIfDone(); setFocus(true); }
      } else {
        if (M.isUnlocked()) setCover(true); // Sichtschutz im App-Umschalter
        if (st === 'background') { M.lock(); M.clearPhotoCache(); setCover(false); }
        if (!awayAt.current) awayAt.current = Date.now();
      }
    });
    return () => sub.remove();
  }, []);

  if (!ready) return <View style={{ flex: 1, backgroundColor: t.bg }} />;

  return (
    <View style={{ flex: 1, backgroundColor: t.bg }}>
      <StatusBar style="auto" />
      <View style={{ flex: 1 }}>
        {tab === 'gehirn' ? <Gehirn openFocus={() => setFocus(true)} openGuide={() => setGuide(true)} /> : null}
        {tab === 'chat' ? <Chat /> : null}
        {tab === 'mappe' ? <Mappe /> : null}
        {tab === 'mehr' ? <Mehr openGuide={() => setGuide(true)} testWait={(a) => setWait(a)} /> : null}
      </View>

      <View style={[s.tabbar, { paddingBottom: Math.max(ins.bottom, 8), backgroundColor: t.card, borderTopColor: t.sep }]}>
        {TABS.map(([id, ic, label]) => (
          <Pressable key={id} onPress={() => { if (tab !== id) tap(); setTab(id); }} style={s.tab} accessibilityRole="tab" accessibilityState={{ selected: tab === id }}>
            <Text style={{ fontSize: 22, opacity: tab === id ? 1 : 0.5 }}>{ic}</Text>
            <Text style={{ fontSize: 11, fontWeight: '600', color: tab === id ? t.blue : t.sec, marginTop: 2 }}>{label}</Text>
          </Pressable>
        ))}
      </View>

      <Animated.View pointerEvents="none" style={[s.toast, { bottom: ins.bottom + 76, opacity: toastA, transform: [{ translateY: toastA.interpolate({ inputRange: [0, 1], outputRange: [20, 0] }) }] }]}>
        <Text style={s.toastT}>{msg}</Text>
      </Animated.View>

      <Wartezeit app={wait} onClose={() => setWait(null)} />
      <Fokus visible={focus} onClose={() => setFocus(false)} />
      <Anleitung visible={guide} onClose={() => setGuide(false)} />
      {cover ? <View style={[StyleSheet.absoluteFill, { backgroundColor: t.bg, alignItems: 'center', justifyContent: 'center' }]}><Text style={{ fontSize: 60 }}>🧠</Text></View> : null}
    </View>
  );
}

const s = StyleSheet.create({
  tabbar: { flexDirection: 'row', borderTopWidth: StyleSheet.hairlineWidth, paddingTop: 6 },
  tab: { flex: 1, alignItems: 'center' },
  toast: { position: 'absolute', left: 20, right: 20, alignItems: 'center' },
  toastT: { backgroundColor: 'rgba(30,30,32,0.94)', color: '#fff', fontSize: 15, paddingHorizontal: 16, paddingVertical: 11, borderRadius: 16, overflow: 'hidden', textAlign: 'center' },
});
