import React, { useEffect, useState, useSyncExternalStore } from 'react';
import { ActivityIndicator, Alert, Dimensions, Image, Modal, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import * as ImagePicker from 'expo-image-picker';
import * as M from '../mappe';
import { toast } from '../store';
import { Btn, Card, Input, Sheet, success, tap, useTheme } from '../ui';

const W = Dimensions.get('window').width;
const TILE = (W - 32 - 12) / 3;

export default function Mappe() {
  useSyncExternalStore(M.mappeSub, M.mappeVer);
  const t = useTheme();
  const ins = useSafeAreaInsets();
  const [secret, setSecret] = useState(false);
  const [open, setOpen] = useState<M.Item[]>([]);
  const [viewer, setViewer] = useState<M.Item | null>(null);
  const [note, setNote] = useState<{ id: string | null; title: string; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => { M.listOpen().then((l) => setOpen([...l])); }, [M.mappeVer()]);
  const unlocked = M.isUnlocked();
  const items = secret ? (unlocked ? M.listSecret() : []) : open;
  const photos = items.filter((x) => x.kind === 'photo');
  const notes = items.filter((x) => x.kind === 'note');

  const addFrom = async (camera: boolean) => {
    const perm = camera ? await ImagePicker.requestCameraPermissionsAsync() : await ImagePicker.requestMediaLibraryPermissionsAsync();
    if (!perm.granted) { toast(camera ? 'Ohne Kamera-Erlaubnis geht das nicht. (Einstellungen › Expo Go)' : 'Ohne Fotos-Erlaubnis geht das nicht.'); return; }
    const opt: ImagePicker.ImagePickerOptions = { mediaTypes: ['images'], quality: 0.85, allowsMultipleSelection: !camera, selectionLimit: 20, exif: false };
    const r = camera ? await ImagePicker.launchCameraAsync(opt) : await ImagePicker.launchImageLibraryAsync(opt);
    if (r.canceled) return;
    setBusy(true);
    try {
      for (const a of r.assets) await M.addPhoto(a.uri, secret, a.width, a.height);
      success();
      toast(secret ? `${r.assets.length} verschlüsselt gespeichert 🔒` : `${r.assets.length} gespeichert`);
      if (secret && !camera) toast('Tipp: Lösch das Original in der Fotos-App, sonst ist es dort noch zu sehen.', 4500);
    } catch { toast('Speichern ging nicht.'); }
    setBusy(false);
  };

  return (
    <View style={{ flex: 1, backgroundColor: t.bg }}>
      <ScrollView contentContainerStyle={{ padding: 16, paddingTop: ins.top + 8, paddingBottom: 30 }} keyboardShouldPersistTaps="handled">
        <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
          <Text style={[m.h1, { color: t.text }]}>Mappe</Text>
          {secret && unlocked ? (
            <Pressable hitSlop={10} onPress={() => { tap(); M.lock(); M.clearPhotoCache(); }}><Text style={{ color: t.blue, fontSize: 17, fontWeight: '600' }}>Sperren 🔒</Text></Pressable>
          ) : null}
        </View>
        <View style={[m.seg, { backgroundColor: t.fill }]}>
          {[['Offen', false], ['🔒 Geheim', true]].map(([l, v]) => (
            <Pressable key={String(v)} onPress={() => { tap(); setSecret(v as boolean); }} style={[m.segBtn, secret === v && { backgroundColor: t.card }]}>
              <Text style={{ color: t.text, fontWeight: secret === v ? '700' : '500', fontSize: 15 }}>{l as string}</Text>
            </Pressable>
          ))}
        </View>

        {secret && !unlocked ? <Gate /> : (
          <>
            <View style={{ flexDirection: 'row', gap: 8, marginBottom: 16 }}>
              <Btn title="🖼️ Fotos" kind="tinted" small onPress={() => addFrom(false)} style={{ flex: 1 }} />
              <Btn title="📷 Kamera" kind="tinted" small onPress={() => addFrom(true)} style={{ flex: 1 }} />
              <Btn title="📝 Notiz" kind="tinted" small onPress={() => setNote({ id: null, title: '', text: '' })} style={{ flex: 1 }} />
            </View>
            {busy ? <ActivityIndicator style={{ marginBottom: 12 }} /> : null}
            {!items.length ? (
              <Text style={{ color: t.sec, fontSize: 16, textAlign: 'center', marginTop: 30 }}>
                {secret ? 'Hier ist noch nichts. Alles hier drin ist verschlüsselt und nur mit deinem Code zu sehen.' : 'Noch leer. Hol Fotos rein oder schreib eine Notiz.'}
              </Text>
            ) : null}
            {notes.length ? <Text style={[m.sec, { color: t.sec }]}>NOTIZEN</Text> : null}
            {notes.map((n) => (
              <Card key={n.id} onPress={() => setNote({ id: n.id, title: n.title || '', text: n.text || '' })} style={{ marginBottom: 8, padding: 14 }}>
                <Text style={{ color: t.text, fontSize: 17, fontWeight: '600' }} numberOfLines={1}>{n.title || 'Ohne Titel'}</Text>
                <Text style={{ color: t.sec, fontSize: 14, marginTop: 2 }} numberOfLines={2}>{new Date(n.t).toLocaleDateString('de-DE')} · {n.text || ''}</Text>
              </Card>
            ))}
            {photos.length ? <Text style={[m.sec, { color: t.sec, marginTop: notes.length ? 10 : 0 }]}>FOTOS</Text> : null}
            <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>
              {photos.map((p) => (
                <Pressable key={p.id} onPress={() => setViewer(p)}>
                  <Thumb item={p} secret={secret} size={TILE} />
                </Pressable>
              ))}
            </View>
            {secret ? <SecretMenu /> : null}
          </>
        )}
      </ScrollView>

      <Viewer item={viewer} secret={secret} onClose={() => setViewer(null)} />
      <Sheet visible={!!note} title={note?.id ? 'Notiz' : 'Neue Notiz'} onClose={async () => {
        if (note && (note.title.trim() || note.text.trim())) { await M.saveNote(secret, note.id, note.title.trim(), note.text); toast('Gespeichert'); }
        setNote(null);
      }}>
        {note ? (
          <>
            <Input value={note.title} onChangeText={(v) => setNote({ ...note, title: v })} placeholder="Titel" style={{ fontSize: 20, fontWeight: '700', marginBottom: 10 }} />
            <Input value={note.text} onChangeText={(v) => setNote({ ...note, text: v })} placeholder="Schreib los …" multiline style={{ minHeight: 280, textAlignVertical: 'top' }} />
            <Text style={{ color: t.sec, fontSize: 13, marginTop: 8 }}>Wird beim Tippen auf „Fertig“ gespeichert.{secret ? ' Verschlüsselt 🔒' : ''}</Text>
            {note.id ? <Btn title="Notiz löschen" kind="plain" color={t.red} style={{ marginTop: 20 }} onPress={() => {
              Alert.alert('Notiz löschen?', 'Das ist endgültig.', [{ text: 'Abbrechen', style: 'cancel' }, { text: 'Löschen', style: 'destructive', onPress: async () => { await M.remove(secret, note.id!); setNote(null); } }]);
            }} /> : null}
          </>
        ) : null}
      </Sheet>
    </View>
  );
}

function Thumb({ item, secret, size }: { item: M.Item; secret: boolean; size: number }) {
  const t = useTheme();
  const [uri, setUri] = useState<string | null>(secret ? null : M.photoUri(item.id));
  useEffect(() => { if (secret) M.secretPhoto(item.id).then(setUri).catch(() => {}); }, [item.id, secret]);
  return (
    <View style={{ width: size, height: size, borderRadius: 10, overflow: 'hidden', backgroundColor: t.fill }}>
      {uri ? <Image source={{ uri }} style={{ width: size, height: size }} /> : null}
    </View>
  );
}

function Viewer({ item, secret, onClose }: { item: M.Item | null; secret: boolean; onClose: () => void }) {
  const ins = useSafeAreaInsets();
  const [uri, setUri] = useState<string | null>(null);
  useEffect(() => {
    setUri(null); if (!item) return;
    if (secret) M.secretPhoto(item.id).then(setUri).catch(() => onClose()); else setUri(M.photoUri(item.id));
  }, [item, secret]);
  if (!item) return null;
  const doMove = async () => {
    if (!M.isUnlocked()) { toast('Erst die geheime Mappe einmal mit Code öffnen.'); return; }
    try { await M.move(secret, item.id); toast(secret ? 'In die offene Mappe verschoben' : 'Ins Geheime verschoben 🔒'); onClose(); } catch { toast('Verschieben ging nicht.'); }
  };
  return (
    <Modal visible animationType="fade" onRequestClose={onClose}>
      <View style={{ flex: 1, backgroundColor: '#000' }}>
        {uri ? <ScrollView maximumZoomScale={4} minimumZoomScale={1} centerContent contentContainerStyle={{ flexGrow: 1, justifyContent: 'center' }}>
          <Image source={{ uri }} style={{ width: W, height: item.w && item.h ? (W * item.h) / item.w : W }} resizeMode="contain" />
        </ScrollView> : <ActivityIndicator color="#fff" style={{ flex: 1 }} />}
        <View style={[m.vbar, { top: ins.top + 6 }]}>
          <Pressable onPress={onClose} hitSlop={12} style={m.vbtn}><Text style={m.vtxt}>✕</Text></Pressable>
        </View>
        <View style={[m.vbottom, { paddingBottom: ins.bottom + 12 }]}>
          <Pressable onPress={doMove} style={m.vbtn2}><Text style={m.vtxt}>{secret ? '🔓 Offen legen' : '🔒 Geheim machen'}</Text></Pressable>
          <Pressable onPress={() => Alert.alert('Foto löschen?', 'Das ist endgültig.', [{ text: 'Abbrechen', style: 'cancel' }, { text: 'Löschen', style: 'destructive', onPress: async () => { await M.remove(secret, item.id); onClose(); } }])} style={m.vbtn2}>
            <Text style={[m.vtxt, { color: '#ff6b6b' }]}>🗑 Löschen</Text>
          </Pressable>
        </View>
      </View>
    </Modal>
  );
}

/* Code festlegen oder eingeben */
function Gate() {
  const t = useTheme();
  const has = M.hasCode();
  const [a, setA] = useState(''); const [b, setB] = useState(''); const [busy, setBusy] = useState(false);
  const go = async () => {
    if (has) {
      setBusy(true); const ok = await M.unlock(a); setBusy(false);
      if (!ok) { toast('Falscher Code'); setA(''); } else success();
      return;
    }
    if (!/^\d{6,}$/.test(a)) return toast('Mindestens 6 Ziffern');
    if (a !== b) return toast('Die Codes sind nicht gleich');
    setBusy(true); await M.setupCode(a); setBusy(false); success(); toast('Geheime Mappe eingerichtet 🔒');
  };
  return (
    <Card style={{ alignItems: 'stretch', marginTop: 10 }}>
      <Text style={{ fontSize: 44, textAlign: 'center' }}>🔒</Text>
      <Text style={{ color: t.text, fontSize: 20, fontWeight: '700', textAlign: 'center', marginTop: 6 }}>{has ? 'Code eingeben' : 'Code festlegen'}</Text>
      <Text style={{ color: t.sec, fontSize: 15, textAlign: 'center', marginVertical: 10 }}>
        {has ? 'Die geheime Mappe sperrt sich sofort, wenn du die App verlässt.' : 'Mindestens 6 Ziffern. Wichtig: Code vergessen heißt, alles Geheime ist weg. Niemand kann ihn zurückholen.'}
      </Text>
      <Input value={a} onChangeText={setA} placeholder="Code" keyboardType="number-pad" secureTextEntry autoFocus maxLength={20} onSubmitEditing={has ? go : undefined} style={{ textAlign: 'center', fontSize: 24, letterSpacing: 6 }} />
      {!has ? <Input value={b} onChangeText={setB} placeholder="Code nochmal" keyboardType="number-pad" secureTextEntry maxLength={20} style={{ textAlign: 'center', fontSize: 24, letterSpacing: 6, marginTop: 8 }} /> : null}
      <Btn title={busy ? 'Moment …' : has ? 'Öffnen' : 'Festlegen'} disabled={busy} onPress={go} style={{ marginTop: 12 }} />
      {has ? <Btn title="Code vergessen?" kind="plain" color={t.sec} small style={{ marginTop: 8 }} onPress={() => Alert.alert('Code vergessen?', 'Ohne Code kann niemand die geheimen Sachen öffnen. Du kannst nur alles Geheime löschen und neu anfangen.', [
        { text: 'Abbrechen', style: 'cancel' },
        { text: 'Alles Geheime löschen', style: 'destructive', onPress: () => Alert.alert('Wirklich alles löschen?', 'Endgültig.', [{ text: 'Nein', style: 'cancel' }, { text: 'Ja, löschen', style: 'destructive', onPress: () => M.wipeSecret() }]) },
      ])} /> : null}
    </Card>
  );
}

function SecretMenu() {
  const t = useTheme();
  const [show, setShow] = useState(false);
  const [o, setO] = useState(''); const [n, setN] = useState(''); const [n2, setN2] = useState(''); const [busy, setBusy] = useState(false);
  return (
    <>
      <Btn title="Code ändern" kind="plain" small color={t.sec} style={{ marginTop: 24 }} onPress={() => setShow(true)} />
      <Sheet visible={show} title="Code ändern" onClose={() => setShow(false)}>
        <Input value={o} onChangeText={setO} placeholder="Alter Code" keyboardType="number-pad" secureTextEntry style={{ marginBottom: 8 }} />
        <Input value={n} onChangeText={setN} placeholder="Neuer Code (mind. 6 Ziffern)" keyboardType="number-pad" secureTextEntry style={{ marginBottom: 8 }} />
        <Input value={n2} onChangeText={setN2} placeholder="Neuer Code nochmal" keyboardType="number-pad" secureTextEntry />
        <Btn title={busy ? 'Moment …' : 'Ändern'} disabled={busy} style={{ marginTop: 12 }} onPress={async () => {
          if (!/^\d{6,}$/.test(n)) return toast('Mindestens 6 Ziffern');
          if (n !== n2) return toast('Die neuen Codes sind nicht gleich');
          setBusy(true); const ok = await M.changeCode(o, n); setBusy(false);
          if (ok) { success(); toast('Code geändert'); setShow(false); setO(''); setN(''); setN2(''); } else toast('Alter Code ist falsch');
        }} />
      </Sheet>
    </>
  );
}

const m = StyleSheet.create({
  h1: { fontSize: 34, fontWeight: '800', marginBottom: 12, marginTop: 4 },
  seg: { flexDirection: 'row', borderRadius: 10, padding: 2, marginBottom: 16 },
  segBtn: { flex: 1, alignItems: 'center', paddingVertical: 8, borderRadius: 8 },
  sec: { fontSize: 13, fontWeight: '600', marginBottom: 8, marginLeft: 4 },
  vbar: { position: 'absolute', left: 12, right: 12, flexDirection: 'row', justifyContent: 'flex-end' },
  vbtn: { width: 40, height: 40, borderRadius: 20, backgroundColor: 'rgba(255,255,255,.18)', alignItems: 'center', justifyContent: 'center' },
  vbottom: { position: 'absolute', bottom: 0, left: 0, right: 0, flexDirection: 'row', justifyContent: 'space-around', paddingTop: 12, backgroundColor: 'rgba(0,0,0,.5)' },
  vbtn2: { paddingVertical: 10, paddingHorizontal: 16 },
  vtxt: { color: '#fff', fontSize: 17, fontWeight: '600' },
});
