import { useState } from 'react';
import {
  Pressable,
  SafeAreaView,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import { CameraView, useCameraPermissions } from 'expo-camera';

type CameraFacing = 'back' | 'front';

export default function App() {
  const [permission, requestPermission] = useCameraPermissions();
  const [facing, setFacing] = useState<CameraFacing>('back');
  const [torchEnabled, setTorchEnabled] = useState(false);

  const hasCameraPermission = permission?.granted === true;

  return (
    <SafeAreaView style={styles.safeArea}>
      <StatusBar barStyle="light-content" />
      <ScrollView contentContainerStyle={styles.content}>
        <View style={styles.header}>
          <View>
            <Text style={styles.eyebrow}>ASSISTIVE VISION</Text>
            <Text style={styles.title}>SightGuard AI</Text>
          </View>
          <View style={styles.modeBadge}>
            <Text style={styles.modeText}>PREVIEW MODE</Text>
          </View>
        </View>

        <View style={styles.cameraFrame}>
          {hasCameraPermission ? (
            <>
              <CameraView
                style={StyleSheet.absoluteFill}
                facing={facing}
                enableTorch={torchEnabled}
              />
              <View style={styles.cameraLabel}>
                <View style={styles.liveDot} />
                <Text style={styles.cameraLabelText}>LIVE CAMERA PREVIEW</Text>
              </View>
              <View style={styles.previewNotice}>
                <Text style={styles.previewNoticeText}>
                  Preview only · no objects are being detected
                </Text>
              </View>
            </>
          ) : (
            <View style={styles.permissionPanel}>
              <Text style={styles.permissionTitle}>Camera access required</Text>
              <Text style={styles.secondaryText}>
                Camera access is used only to show a live preview on this device.
              </Text>
              <Pressable
                accessibilityRole="button"
                onPress={requestPermission}
                style={({ pressed }) => [styles.primaryButton, pressed && styles.pressed]}
              >
                <Text style={styles.primaryButtonText}>ENABLE CAMERA PREVIEW</Text>
              </Pressable>
            </View>
          )}
        </View>

        {hasCameraPermission && (
          <View style={styles.controls}>
            <ControlButton
              label="SWITCH CAMERA"
              onPress={() => setFacing((current) => (current === 'back' ? 'front' : 'back'))}
            />
            <ControlButton
              label={torchEnabled ? 'TORCH ON' : 'TORCH OFF'}
              onPress={() => setTorchEnabled((enabled) => !enabled)}
            />
          </View>
        )}

        <View style={styles.pipelineCard}>
          <Text style={styles.sectionEyebrow}>VISION PIPELINE</Text>
          <Text style={styles.pipelineTitle}>Detection is not connected</Text>
          <Text style={styles.secondaryText}>
            Object detection, depth estimates, voice alerts, and hazard prioritization are
            unavailable in this Expo Go shell.
          </Text>
        </View>

        <Text style={styles.safetyNotice}>
          SightGuard AI is a supplemental awareness aid, not a replacement for a white cane,
          guide dog, or orientation and mobility training. Do not rely on this preview for
          navigation or obstacle avoidance.
        </Text>
      </ScrollView>
    </SafeAreaView>
  );
}

function ControlButton({ label, onPress }: { label: string; onPress: () => void }) {
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [styles.controlButton, pressed && styles.pressed]}
    >
      <Text style={styles.controlButtonText}>{label}</Text>
    </Pressable>
  );
}

const colors = {
  background: '#05080D',
  panel: '#101821',
  border: '#1C3944',
  cyan: '#54F5E7',
  muted: '#9BAEB8',
  text: '#F3FAFC',
  warning: '#FFD36A',
};

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: colors.background,
  },
  content: {
    flexGrow: 1,
    padding: 20,
    paddingBottom: 32,
    gap: 18,
  },
  header: {
    minHeight: 58,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  eyebrow: {
    color: colors.cyan,
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 2,
  },
  title: {
    color: colors.text,
    fontSize: 24,
    fontWeight: '800',
    marginTop: 4,
  },
  modeBadge: {
    borderWidth: 1,
    borderColor: colors.cyan,
    borderRadius: 16,
    paddingHorizontal: 10,
    paddingVertical: 7,
  },
  modeText: {
    color: colors.cyan,
    fontSize: 10,
    fontWeight: '700',
    letterSpacing: 1,
  },
  cameraFrame: {
    height: 380,
    overflow: 'hidden',
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 18,
    backgroundColor: '#0A1118',
    justifyContent: 'center',
  },
  cameraLabel: {
    position: 'absolute',
    top: 14,
    left: 14,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    borderRadius: 12,
    paddingHorizontal: 10,
    paddingVertical: 7,
    backgroundColor: '#05080DCC',
  },
  liveDot: {
    width: 7,
    height: 7,
    borderRadius: 4,
    backgroundColor: colors.cyan,
  },
  cameraLabelText: {
    color: colors.text,
    fontSize: 10,
    fontWeight: '700',
    letterSpacing: 1,
  },
  previewNotice: {
    position: 'absolute',
    bottom: 12,
    alignSelf: 'center',
    borderRadius: 12,
    paddingHorizontal: 12,
    paddingVertical: 8,
    backgroundColor: '#05080DCC',
  },
  previewNoticeText: {
    color: colors.text,
    fontSize: 12,
    fontWeight: '600',
  },
  permissionPanel: {
    alignItems: 'center',
    paddingHorizontal: 24,
    gap: 14,
  },
  permissionTitle: {
    color: colors.text,
    fontSize: 19,
    fontWeight: '700',
    textAlign: 'center',
  },
  secondaryText: {
    color: colors.muted,
    fontSize: 14,
    lineHeight: 21,
  },
  primaryButton: {
    minHeight: 46,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: 12,
    paddingHorizontal: 18,
    backgroundColor: colors.cyan,
  },
  primaryButtonText: {
    color: colors.background,
    fontSize: 12,
    fontWeight: '800',
    letterSpacing: 0.8,
  },
  controls: {
    flexDirection: 'row',
    gap: 12,
  },
  controlButton: {
    flex: 1,
    minHeight: 48,
    alignItems: 'center',
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 12,
    backgroundColor: colors.panel,
  },
  controlButtonText: {
    color: colors.cyan,
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 0.5,
  },
  pressed: {
    opacity: 0.75,
  },
  pipelineCard: {
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 16,
    padding: 16,
    backgroundColor: colors.panel,
    gap: 8,
  },
  sectionEyebrow: {
    color: colors.cyan,
    fontSize: 10,
    fontWeight: '700',
    letterSpacing: 1.5,
  },
  pipelineTitle: {
    color: colors.text,
    fontSize: 17,
    fontWeight: '700',
  },
  safetyNotice: {
    color: colors.warning,
    fontSize: 12,
    lineHeight: 18,
  },
});
