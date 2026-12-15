/* Fokus-Zeit: Handy weglegen. Läuft über Zeitstempel weiter, auch wenn die App zu ist. */
import React, { useEffect, useState } from 'react';
import { Modal, Pressable, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import * as Speech from 'expo-speech';
import Brain from '../Brain';
import { S, focusCancel, focusFinishIfDone, focusStart, toast, useStore } from '../store';
import { Btn, success, useTheme } from '../ui';

const MINS = [5, 10, 15, 25, 45];

export default function Fokus({ visible, onClose }: { visible: boolean; onClose: () => void }) {
  const s = useStore();
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [min, setMin] = useState(25);
  const [, setTick] = useState(0);
  const [done, setDone] = useState<number | null>(null);

  useEffect(() => {
    if (!visible) return;
    const i = setInterval(() => {
      const f = S.focusRun;
      if (f && focusFinishIfDone()) {
        setDone(f.min); success();
        try { Speech.speak('Geschafft! Deine Fokus-Zeit ist vorbei.', { language: 'de-DE' }); } catch { /* egal */ }
      }
      setTick((x) => x + 1);
    }, 500);
    return () => clearInterval(i);
  }, [visible]);

  const f = s.focusRun;
  let big = `${min}:00`, label = 'Fokus-Zeit';
  if (done) { big = `+${done} Min`; label = 'Geschafft! 🎉'; }
  else if (f) {
    const sec = Math.max(0, Math.ceil((f.end - Date.now()) / 1000));
    big = `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, '0')}`; label = 'Fokus läuft …';
  }
  const close = () => { setDone(null); onClose(); };

  return (
    <Modal visible={visible} animationType="slide" onRequestClose={close}>
      <View style={{ flex: 1, backgroundColor: '#14112b', padding: 24, paddingTop: ins.top + 30, paddingBottom: ins.bottom + 24, alignItems: 'center' }}>
        <Brain level={Math.max(S.level, 60)} size={150} />
        <Text style={{ color: '#b9b4ff', fontSize: 17, fontWeight: '600', marginTop: 16 }}>{label}</Text>
        <Text style={{ color: '#fff', fontSize: 72, fontWeight: '200', fontVariant: ['tabular-nums'], marginVertical: 8 }}>{big}</Text>
        {!f && !done ? (
          <View style={{ flexDirection: 'row', gap: 8, marginVertical: 12 }}>
            {MINS.map((m) => (
              <Pressable key={m} onPress={() => setMin(m)} style={{ paddingVertical: 10, paddingHorizontal: 14, borderRadius: 20, backgroundColor: m === min ? '#7a6cff' : 'rgba(255,255,255,.1)' }}>
                <Text style={{ color: '#fff', fontSize: 16, fontWeight: '600' }}>{m}</Text>
              </Pressable>
            ))}
          </View>
        ) : null}
        <Text style={{ color: 'rgba(255,255,255,.7)', fontSize: 16, textAlign: 'center', marginTop: 8, lineHeight: 22 }}>
          {done ? 'Stark! Deine Fokus-Zeit ist gespeichert.' : f ? 'Leg das Handy weg. Du kannst die App ruhig schließen, die Zeit läuft weiter.' : 'Wähle die Minuten und leg los. Zählt für Missionen und Abzeichen.'}
        </Text>
        <View style={{ flex: 1 }} />
        <View style={{ alignSelf: 'stretch', gap: 10 }}>
          {!f && !done ? <Btn title="Los geht's" color="#7a6cff" onPress={() => focusStart(min)} /> : null}
          <Btn title={done ? 'Fertig' : f ? 'Abbrechen' : 'Schließen'} kind="tinted" color="#ffffff" onPress={() => {
            if (f && !done) { focusCancel(); toast('Fokus abgebrochen. Nächstes Mal klappt’s!'); }
            close();
          }} />
        </View>
      </View>
    </Modal>
  );
}
