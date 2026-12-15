/* Gemeinsame Bausteine: Farben, Karten, Knöpfe, Zeilen. Schlichtes iOS-Design, hell und dunkel. */
import React from 'react';
import { Pressable, StyleSheet, Text, TextInput, TextInputProps, useColorScheme, View, ViewStyle, Modal, ScrollView } from 'react-native';
import * as Haptics from 'expo-haptics';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

export const light = {
  bg: '#f2f2f7', card: '#ffffff', text: '#000000', sec: '#8a8a8e', sep: 'rgba(60,60,67,0.18)', fill: 'rgba(120,120,128,0.12)',
  blue: '#007aff', green: '#34c759', orange: '#ff9500', red: '#ff3b30', purple: '#af52de', pink: '#ff2d55', yellow: '#ffcc00',
};
export const dark: typeof light = {
  bg: '#000000', card: '#1c1c1e', text: '#ffffff', sec: '#98989f', sep: 'rgba(84,84,88,0.6)', fill: 'rgba(120,120,128,0.24)',
  blue: '#0a84ff', green: '#30d158', orange: '#ff9f0a', red: '#ff453a', purple: '#bf5af2', pink: '#ff375f', yellow: '#ffd60a',
};
export type Theme = typeof light;
export function useTheme(): Theme { return useColorScheme() === 'dark' ? dark : light; }

export const tap = () => { Haptics.selectionAsync().catch(() => {}); };
export const thump = () => { Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Medium).catch(() => {}); };
export const success = () => { Haptics.notificationAsync(Haptics.NotificationFeedbackType.Success).catch(() => {}); };

export function Card({ children, style, onPress }: { children: React.ReactNode; style?: ViewStyle | ViewStyle[]; onPress?: () => void }) {
  const t = useTheme();
  const base = [st.card, { backgroundColor: t.card }, style as any];
  if (!onPress) return <View style={base}>{children}</View>;
  return (
    <Pressable onPress={() => { tap(); onPress(); }} style={({ pressed }) => [...base, pressed && { opacity: 0.7, transform: [{ scale: 0.985 }] }]}>
      {children}
    </Pressable>
  );
}

export function SectionTitle({ children, right }: { children: React.ReactNode; right?: React.ReactNode }) {
  const t = useTheme();
  return (
    <View style={st.secRow}>
      <Text style={[st.secTitle, { color: t.text }]}>{children}</Text>
      {right ? <Text style={{ color: t.sec, fontSize: 15 }}>{right}</Text> : null}
    </View>
  );
}

export function Btn({ title, onPress, kind = 'filled', color, disabled, small, style }: {
  title: string; onPress: () => void; kind?: 'filled' | 'tinted' | 'plain'; color?: string; disabled?: boolean; small?: boolean; style?: ViewStyle;
}) {
  const t = useTheme();
  const c = color || t.blue;
  const bg = kind === 'filled' ? c : kind === 'tinted' ? c + '22' : 'transparent';
  const fg = kind === 'filled' ? '#fff' : c;
  return (
    <Pressable
      disabled={disabled}
      onPress={() => { tap(); onPress(); }}
      style={({ pressed }) => [st.btn, small && st.btnSmall, { backgroundColor: bg, opacity: disabled ? 0.4 : pressed ? 0.7 : 1 }, style]}
    >
      <Text style={[st.btnText, small && { fontSize: 15 }, { color: fg }]}>{title}</Text>
    </Pressable>
  );
}

export function Row({ label, value, onPress, color, last, right }: { label: string; value?: string; onPress?: () => void; color?: string; last?: boolean; right?: React.ReactNode }) {
  const t = useTheme();
  const inner = (
    <View style={[st.row, !last && { borderBottomWidth: StyleSheet.hairlineWidth, borderBottomColor: t.sep }]}>
      <Text style={[st.rowLabel, { color: color || t.text }]} numberOfLines={2}>{label}</Text>
      {right ?? (value !== undefined ? <Text style={[st.rowValue, { color: t.sec }]}>{value}</Text> : null)}
      {onPress && !right ? <Text style={{ color: t.sec, fontSize: 20, marginLeft: 6 }}>›</Text> : null}
    </View>
  );
  if (!onPress) return inner;
  return <Pressable onPress={() => { tap(); onPress(); }} style={({ pressed }) => pressed && { opacity: 0.6 }}>{inner}</Pressable>;
}

export function Input(p: TextInputProps) {
  const t = useTheme();
  return <TextInput placeholderTextColor={t.sec} {...p} style={[st.input, { backgroundColor: t.fill, color: t.text }, p.style]} />;
}

export function Bar({ pct, color, height = 8 }: { pct: number; color: string; height?: number }) {
  const t = useTheme();
  return (
    <View style={{ height, borderRadius: height, backgroundColor: t.fill, overflow: 'hidden' }}>
      <View style={{ width: `${Math.max(0, Math.min(100, pct))}%`, height: '100%', backgroundColor: color, borderRadius: height }} />
    </View>
  );
}

/* Blatt von unten (für Details, Einstellungen, Editor) */
export function Sheet({ visible, title, onClose, children, scroll = true }: { visible: boolean; title: string; onClose: () => void; children: React.ReactNode; scroll?: boolean }) {
  const t = useTheme();
  const ins = useSafeAreaInsets();
  return (
    <Modal visible={visible} animationType="slide" presentationStyle="pageSheet" onRequestClose={onClose}>
      <View style={{ flex: 1, backgroundColor: t.bg }}>
        <View style={st.sheetHead}>
          <Text style={[st.sheetTitle, { color: t.text }]} numberOfLines={1}>{title}</Text>
          <Pressable onPress={onClose} hitSlop={12}><Text style={{ color: t.blue, fontSize: 17, fontWeight: '600' }}>Fertig</Text></Pressable>
        </View>
        {scroll ? (
          <ScrollView contentContainerStyle={{ padding: 16, paddingBottom: ins.bottom + 40 }} keyboardShouldPersistTaps="handled">{children}</ScrollView>
        ) : <View style={{ flex: 1 }}>{children}</View>}
      </View>
    </Modal>
  );
}

export const st = StyleSheet.create({
  card: { borderRadius: 18, padding: 16, marginBottom: 14 },
  secRow: { flexDirection: 'row', alignItems: 'baseline', justifyContent: 'space-between', marginTop: 10, marginBottom: 8, paddingHorizontal: 4 },
  secTitle: { fontSize: 22, fontWeight: '700' },
  btn: { borderRadius: 14, paddingVertical: 14, paddingHorizontal: 18, alignItems: 'center', justifyContent: 'center' },
  btnSmall: { paddingVertical: 8, paddingHorizontal: 14, borderRadius: 12 },
  btnText: { fontSize: 17, fontWeight: '600' },
  row: { flexDirection: 'row', alignItems: 'center', minHeight: 46, paddingVertical: 10 },
  rowLabel: { flex: 1, fontSize: 17 },
  rowValue: { fontSize: 17 },
  input: { borderRadius: 12, paddingHorizontal: 14, paddingVertical: 12, fontSize: 17 },
  sheetHead: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 18, paddingTop: 18, paddingBottom: 10 },
  sheetTitle: { fontSize: 20, fontWeight: '700', flex: 1, marginRight: 12 },
  small: { fontSize: 13 },
});
