<script setup lang="ts">
import { inject, onMounted, ref } from "vue";
import { useI18n } from "vue-i18n";
import "@m3e/web/dialog";
import "@m3e/web/button";

const { t } = useI18n();
const addBackButtonHook = inject<(id: string, hook: () => void) => void>("addBackButtonHook")!;
const removeBackButtonHook = inject<(id: string) => void>("removeBackButtonHook")!;

const dialog = ref<HTMLElement & { show: () => Promise<void>; hide: (returnValue?: string) => Promise<void> }>();
const report = ref("");
const copied = ref(false);
let copiedTimeout: ReturnType<typeof setTimeout> | undefined;

const show = (markdownReport: string) => {
  report.value = markdownReport;
  copied.value = false;
  addBackButtonHook("errorDetails", () => {
    void dialog.value!.hide();
  });
  void dialog.value!.show();
};

const copy = async () => {
  try {
    await navigator.clipboard.writeText(report.value);
  } catch (e) {
    console.warn("Copying the error details failed", e);
    return;
  }
  copied.value = true;
  clearTimeout(copiedTimeout);
  copiedTimeout = setTimeout(() => {
    copied.value = false;
  }, 2000);
};

onMounted(() => {
  dialog.value!.addEventListener("closed", () => {
    removeBackButtonHook("errorDetails");
  });
});

defineExpose({ show });
</script>

<template>
  <!-- eslint-disable vue/no-deprecated-slot-attribute false positive: m3e-dialog uses 'slot' -->
  <m3e-dialog ref="dialog" class="errorDetails" data-test="error-details-dialog">
    <span slot="header">{{ t("errorDetails.headline") }}</span>
    <div>
      <p>{{ t("errorDetails.description") }}</p>
      <pre data-test="error-details-report">{{ report }}</pre>
    </div>
    <div slot="actions">
      <m3e-button @click="copy" data-test="error-details-copy">
        {{ copied ? t("errorDetails.copied") : t("errorDetails.copy") }}
      </m3e-button>
      <m3e-button @click="dialog!.hide()">{{ t("close") }}</m3e-button>
    </div>
  </m3e-dialog>
  <!-- eslint-enable vue/no-deprecated-slot-attribute -->
</template>

<style lang="scss" scoped>
m3e-dialog {
  --m3e-dialog-container-color: var(--mdc-theme-surface);
  --m3e-dialog-header-color: var(--mdc-theme-on-surface);
  --m3e-dialog-content-color: var(--mdc-theme-on-surface);
  --m3e-dialog-color: var(--mdc-theme-on-surface);
}

pre {
  margin: 0;
  padding: 12px;
  border-radius: 8px;
  background: var(--md-sys-color-surface-container-highest, rgba(127, 127, 127, 0.15));
  font-size: 0.75rem;
  line-height: 1.4;
  white-space: pre-wrap;
  word-break: break-word;
  user-select: text;
}
</style>
