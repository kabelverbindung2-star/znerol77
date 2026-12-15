import React, { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { ActivityIndicator, Image, KeyboardAvoidingView, Linking, Platform, Pressable, ScrollView, StyleSheet, Text, View, ActionSheetIOS, Alert, type ScrollViewInstance } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import * as Clipboard from 'expo-clipboard';
import * as Speech from 'expo-speech';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { Msg, LOG_KEY, botName, meta, reply } from '../chat';
import { S, checkBadges, save, toast } from '../store';
import { addImageFromUrl } from '../mappe';
import { Input, tap, useTheme } from '../ui';

/* Verlauf lebt hier (im Arbeitsspeicher). Gespeichert wird nur, wenn „Chat speichern“ an ist. */
let log: Msg[] = [];
let v = 0; const subs = new Set<() => void>();
const bump = () => { v++; subs.forEach((f) => f()); if (!meta.noSave) AsyncStorage.setItem(LOG_KEY, JSON.stringify(log.slice(-80))).catch(() => {}); };
export async function loadChatLog() {
  if (meta.noSave) { log = []; AsyncStorage.removeItem(LOG_KEY).catch(() => {}); return; }
  try { log = JSON.parse((await AsyncStorage.getItem(LOG_KEY)) || '[]'); } catch { log = []; }
}
export function clearChat() { log = []; bump(); }
let busy = false;
export const chatBusy = () => busy;

const SUGG = ['Erzähl einen Witz', 'Bild von einer Katze im Weltall', 'Was ist ein schwarzes Loch?', "Wie geht's meinem Gehirn?", 'Würfel', '12 x 8', 'Schnick Schnack Schnuck'];
let idc = 0; const nid = () => `${Date.now()}-${idc++}`;

export default function Chat() {
  useSyncExternalStore((cb) => { subs.add(cb); return () => subs.delete(cb); }, () => v);
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [txt, setTxt] = useState('');
  const [status, setStatus] = useState('');
  const [thinking, setThinking] = useState(false);
  const scroll = useRef<ScrollViewInstance>(null);

  useEffect(() => { setTimeout(() => scroll.current?.scrollToEnd({ animated: false }), 50); }, []);

  const send = async (raw?: string) => {
    const q = (raw ?? txt).trim(); if (!q || busy) return;
    tap(); setTxt('');
    log.push({ id: nid(), me: true, t: q }); bump();
    S.fun.msgs = (S.fun.msgs || 0) + 1; save(); checkBadges();
    busy = true; setThinking(true);
    try {
      const r = await reply(q, log, (sec) => setStatus(`Gratis-KI ist im Takt: noch ${sec} s …`));
      log.push({ id: nid(), ...r });
    } catch {
      log.push({ id: nid(), t: 'Hoppla, da ging was schief. Nochmal?' });
    } finally { busy = false; setThinking(false); setStatus(''); bump(); }
  };

  const msgMenu = (m: Msg) => {
    const opts = ['Kopieren', 'Vorlesen', ...(m.img ? ['Bild in Mappe speichern'] : []), 'Abbrechen'];
    const run = async (i: number) => {
      const o = opts[i];
      if (o === 'Kopieren') { await Clipboard.setStringAsync(m.t); toast('Kopiert'); }
      if (o === 'Vorlesen') { Speech.stop(); Speech.speak(m.t, { language: 'de-DE' }); }
      if (o === 'Bild in Mappe speichern' && m.img) {
        try { await addImageFromUrl(m.img); toast('In der Mappe gespeichert ✓'); } catch { toast('Speichern ging nicht. Nochmal?'); }
      }
    };
    if (Platform.OS === 'ios') ActionSheetIOS.showActionSheetWithOptions({ options: opts, cancelButtonIndex: opts.length - 1 }, run);
    else Alert.alert('Nachricht', undefined, opts.slice(0, -1).map((o, i) => ({ text: o, onPress: () => run(i) })));
  };

  return (
    <KeyboardAvoidingView style={{ flex: 1, backgroundColor: t.bg }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <View style={[c.head, { paddingTop: ins.top + 6, borderBottomColor: t.sep, backgroundColor: t.bg }]}>
        <Text style={{ fontSize: 26 }}>🧠</Text>
        <View style={{ flex: 1, marginLeft: 10 }}>
          <Text style={{ color: t.text, fontSize: 18, fontWeight: '700' }}>{botName()}</Text>
          <Text style={{ color: t.sec, fontSize: 12 }}>{meta.ki === 'fast' ? 'Online-KI an · gratis' : 'Offline-Modus'}{meta.noSave ? ' · wird nicht gespeichert' : ''}</Text>
        </View>
        {log.length ? <Pressable hitSlop={10} onPress={() => { tap(); clearChat(); }}><Text style={{ color: t.blue, fontSize: 16 }}>Leeren</Text></Pressable> : null}
      </View>

      <ScrollView ref={scroll} style={{ flex: 1 }} contentContainerStyle={{ padding: 12, paddingBottom: 20 }}
        onContentSizeChange={() => scroll.current?.scrollToEnd({ animated: true })} keyboardDismissMode="interactive">
        {!log.length ? (
          <View style={{ alignItems: 'center', marginTop: 40, paddingHorizontal: 20 }}>
            <Text style={{ fontSize: 56 }}>💬</Text>
            <Text style={{ color: t.text, fontSize: 20, fontWeight: '700', marginTop: 8 }}>Frag {botName()} was!</Text>
            <Text style={{ color: t.sec, fontSize: 15, textAlign: 'center', marginTop: 6 }}>
              Fragen, Witze, Rechnen, „Bild von …“. {meta.noSave ? 'Der Chat verschwindet, wenn du die App länger als 1 Minute verlässt.' : ''}
            </Text>
          </View>
        ) : null}
        {log.map((m) => (
          <Pressable key={m.id} onLongPress={() => msgMenu(m)} delayLongPress={300}
            style={[c.bubble, m.me ? [c.me, { backgroundColor: t.blue }] : [c.bot, { backgroundColor: t.card }]]}>
            {m.img ? <ChatImage uri={m.img} /> : null}
            <Text style={{ color: m.me ? '#fff' : t.text, fontSize: 17, lineHeight: 23 }}>{m.t}</Text>
            {m.src ? <Text onPress={() => Linking.openURL(m.src!)} style={{ color: t.blue, fontSize: 13, marginTop: 6 }}>{m.srcName} ›</Text> : null}
            {m.tag ? <Text style={{ color: t.sec, fontSize: 11, marginTop: 4 }}>{m.tag}</Text> : null}
            {m.img ? <Text style={{ color: t.sec, fontSize: 11, marginTop: 2 }}>Lange drücken zum Speichern</Text> : null}
          </Pressable>
        ))}
        {thinking ? (
          <View style={[c.bubble, c.bot, { backgroundColor: t.card, flexDirection: 'row', alignItems: 'center' }]}>
            <ActivityIndicator color={t.sec} /><Text style={{ color: t.sec, marginLeft: 8, fontSize: 15 }}>{status || 'denkt nach …'}</Text>
          </View>
        ) : null}
      </ScrollView>

      {!log.length || (!thinking && log.length < 2) ? (
        <ScrollView horizontal showsHorizontalScrollIndicator={false} style={{ flexGrow: 0 }} contentContainerStyle={{ paddingHorizontal: 12, gap: 8, paddingBottom: 8 }}>
          {SUGG.map((s) => (
            <Pressable key={s} onPress={() => send(s)} style={[c.chip, { backgroundColor: t.fill }]}><Text style={{ color: t.text, fontSize: 15 }}>{s}</Text></Pressable>
          ))}
        </ScrollView>
      ) : null}
      <View style={[c.inputRow, { borderTopColor: t.sep, paddingBottom: 8 }]}>
        <Input value={txt} onChangeText={setTxt} placeholder="Nachricht" onSubmitEditing={() => send()} returnKeyType="send" style={{ flex: 1, borderRadius: 20, paddingVertical: 10 }} />
        <Pressable onPress={() => send()} disabled={!txt.trim() || thinking} style={[c.send, { backgroundColor: txt.trim() && !thinking ? t.blue : t.fill }]}>
          <Text style={{ color: '#fff', fontSize: 20, fontWeight: '800' }}>↑</Text>
        </Pressable>
      </View>
    </KeyboardAvoidingView>
  );
}

function ChatImage({ uri }: { uri: string }) {
  const t = useTheme();
  const [state, setState] = useState<'load' | 'ok' | 'err'>('load');
  const [key, setKey] = useState(0);
  return (
    <View style={{ width: 240, height: 240, borderRadius: 14, overflow: 'hidden', backgroundColor: t.fill, marginBottom: 8, alignItems: 'center', justifyContent: 'center' }}>
      <Image key={key} source={{ uri }} style={StyleSheet.absoluteFill} onLoad={() => setState('ok')} onError={() => setState('err')} />
      {state === 'load' ? <><ActivityIndicator /><Text style={{ color: t.sec, fontSize: 12, marginTop: 6 }}>Bild wird gemalt …</Text></> : null}
      {state === 'err' ? <Text onPress={() => { setState('load'); setKey((k) => k + 1); }} style={{ color: t.blue, textAlign: 'center', padding: 10 }}>Gratis-Dienst ist gerade voll. Tippen zum Nochmal-Versuchen (am besten nach 45 s).</Text> : null}
    </View>
  );
}

const c = StyleSheet.create({
  head: { flexDirection: 'row', alignItems: 'center', paddingHorizontal: 16, paddingBottom: 10, borderBottomWidth: StyleSheet.hairlineWidth },
  bubble: { maxWidth: '84%', borderRadius: 20, paddingHorizontal: 14, paddingVertical: 9, marginVertical: 4 },
  me: { alignSelf: 'flex-end', borderBottomRightRadius: 6 },
  bot: { alignSelf: 'flex-start', borderBottomLeftRadius: 6 },
  chip: { borderRadius: 18, paddingHorizontal: 14, paddingVertical: 8 },
  inputRow: { flexDirection: 'row', alignItems: 'center', gap: 8, paddingHorizontal: 12, paddingTop: 8, borderTopWidth: StyleSheet.hairlineWidth },
  send: { width: 40, height: 40, borderRadius: 20, alignItems: 'center', justifyContent: 'center' },
});
