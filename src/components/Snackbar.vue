<script setup lang="ts">
import "@m3e/web/snackbar";
import { PropType, computed, onUnmounted, ref, watch } from "vue";

type SnackbarAction = {
  label: string;
  callback: () => void;
};

declare global {
  interface Window {
    M3eSnackbar?: {
      open: (
        message: string,
        actionOrDismissibleOrOptions?: string | boolean | { duration?: number; actionCallback?: () => void },
        dismissibleOrOptions?: boolean | { duration?: number; actionCallback?: () => void },
        options?: { duration?: number; actionCallback?: () => void },
      ) => void;
      dismiss: () => void;
    };
  }
}

const props = defineProps({
  timeoutMs: {
    type: Number,
    default: 5000,
  },
  closeOnEscape: {
    type: Boolean,
    default: true,
  },
  labelText: {
    type: String,
    default: "Can't send photo. Retry in 5 seconds.",
  },
  action: {
    type: Object as PropType<SnackbarAction | null>,
    default: null,
  },
  actionButtonText: {
    type: String,
    default: "",
  },
});

const isOpen = ref(false);
const timeoutMs = ref(props.timeoutMs);
const closeOnEscape = ref(props.closeOnEscape);
const labelText = ref(props.labelText);
const labelHtml = ref<string | null>(null);
const action = ref<SnackbarAction | null>(props.action);
const actionButtonText = ref(props.actionButtonText);
const htmlSnackbar = ref<(HTMLElement & {
  action?: string;
  dismissible?: boolean;
  duration?: number;
  isActionTaken?: boolean;
  open?: boolean;
}) | null>(null);
const deferredOpenTimer = ref<number | null>(null);
const hasAction = computed(() => {
  return !!(action.value?.label || actionButtonText.value);
});

const isSplashVisible = () => {
  const splash = document.querySelector(".loading.wrapper") as HTMLElement | null;
  if (!splash) {
    return false;
  }

  const opacity = Number.parseFloat(window.getComputedStyle(splash).opacity || "0");
  return opacity > 0.01;
};

const setAction = (newAction: SnackbarAction | null) => {
  action.value = newAction;
};
const setLabelText = (newLabelText: string) => {
  labelHtml.value = null;
  labelText.value = newLabelText;
};
const setLabelHtml = (newLabelHtml: string | null) => {
  labelHtml.value = newLabelHtml;
};

const open = () => {
  if (!window.M3eSnackbar) {
    return;
  }

  if (isSplashVisible()) {
    if (deferredOpenTimer.value !== null) {
      window.clearTimeout(deferredOpenTimer.value);
    }
    deferredOpenTimer.value = window.setTimeout(() => {
      deferredOpenTimer.value = null;
      open();
    }, 50);
    return;
  }

  isOpen.value = true;
  emit("onOpening");

  const message = labelHtml.value ?? labelText.value;
  const duration = timeoutMs.value < 0 ? 24 * 60 * 60 * 1000 : timeoutMs.value;

  // M3eSnackbar.open() always escapes message content by creating a text node.
  // For rich snippets (e.g. bold run title/runner names), create the element directly.
  if (labelHtml.value) {
    const snackbar = document.createElement("m3e-snackbar") as HTMLElement & {
      action?: string;
      dismissible?: boolean;
      duration?: number;
      isActionTaken?: boolean;
      open?: boolean;
    };

    snackbar.duration = duration;
    // no close button, matching the previous MDC snackbar; actions, timeouts and close() dismiss it
    snackbar.dismissible = false;

    if (hasAction.value) {
      snackbar.action = action.value?.label ?? actionButtonText.value;
    }

    const content = document.createElement("span");
    content.innerHTML = labelHtml.value;
    snackbar.append(content);

    snackbar.addEventListener("toggle", (event: Event) => {
      const toggleEvent = event as ToggleEvent;
      if (toggleEvent.newState !== "closed") {
        return;
      }

      snackbar.remove();
      if (htmlSnackbar.value === snackbar) {
        htmlSnackbar.value = null;
      }

      if (snackbar.isActionTaken) {
        action.value?.callback();
        emit("onClosing", "action");
        emit("onClosed", "action");
        isOpen.value = false;
        return;
      }

      if (isOpen.value) {
        isOpen.value = false;
        emit("onClosing", "dismiss");
        emit("onClosed", "dismiss");
      }
    });

    document.body.append(snackbar);
    // m3e-snackbar drives its popover through `open`; calling showPopover() directly gets undone
    snackbar.open = true;
    htmlSnackbar.value = snackbar;

    emit("onOpened");
    if (timeoutMs.value >= 0) {
      setTimeout(() => {
        if (!isOpen.value) {
          return;
        }
        isOpen.value = false;
        emit("onClosing", "timeout");
        emit("onClosed", "timeout");
      }, duration + 10);
    }
    return;
  }

  if (hasAction.value) {
    const actionLabel = action.value?.label ?? actionButtonText.value;
    window.M3eSnackbar.open(message, actionLabel, false, {
      duration,
      actionCallback: () => {
        action.value?.callback();
        emit("onClosing", "action");
        emit("onClosed", "action");
        isOpen.value = false;
      },
    });
  } else {
    window.M3eSnackbar.open(message, false, {
      duration,
    });
  }

  emit("onOpened");
  if (timeoutMs.value >= 0) {
    setTimeout(() => {
      if (!isOpen.value) {
        return;
      }
      isOpen.value = false;
      emit("onClosing", "timeout");
      emit("onClosed", "timeout");
    }, duration + 10);
  }
};
const close = (reason?: string) => {
  if (!window.M3eSnackbar) {
    return;
  }
  if (deferredOpenTimer.value !== null) {
    window.clearTimeout(deferredOpenTimer.value);
    deferredOpenTimer.value = null;
  }
  if (htmlSnackbar.value) {
    htmlSnackbar.value.open = false;
  }
  htmlSnackbar.value?.remove();
  htmlSnackbar.value = null;
  window.M3eSnackbar.dismiss();
  isOpen.value = false;
  emit("onClosing", reason ?? "dismiss");
  emit("onClosed", reason ?? "dismiss");
};

const emit = defineEmits<{
  (e: "onOpening"): void;
  (e: "onOpened"): void;
  (e: "onClosing", reason: string): void;
  (e: "onClosed", reason: string): void;
}>();

watch(() => props.action, (val) => {
  setAction(val);
}, { deep: true });
watch(() => props.actionButtonText, (val) => {
  actionButtonText.value = val;
});
watch(() => props.labelText, (val) => {
  labelText.value = val;
});
watch(() => props.timeoutMs, (val) => {
  timeoutMs.value = val;
});
watch(() => props.closeOnEscape, (val) => {
  closeOnEscape.value = val;
});

onUnmounted(() => {
  if (deferredOpenTimer.value !== null) {
    window.clearTimeout(deferredOpenTimer.value);
    deferredOpenTimer.value = null;
  }
});

defineExpose({
  isOpen,
  hasAction,
  timeoutMs,
  closeOnEscape,
  labelText,
  labelHtml,
  action,
  actionButtonText,
  setAction,
  setLabelText,
  setLabelHtml,
  open,
  close,
});
</script>
<template>
  <span class="snackbar-anchor" aria-hidden="true"></span>
</template>
<style lang="scss">
.snackbar-anchor {
  display: none;
}

// keeps the look of the previous MDC snackbar: a dark surface in both themes,
// floating 8px above the bottom edge and spanning the width on phones
m3e-snackbar {
  --m3e-snackbar-margin: calc(var(--safe-area-inset-bottom, 0px) + 8px);
  --m3e-snackbar-container-color: #333333;
  --m3e-snackbar-container-shape: 4px;
  --m3e-snackbar-padding: 0 8px 0 16px;
  --m3e-snackbar-min-width: 344px;
  --m3e-snackbar-max-width: 672px;
  --m3e-snackbar-supporting-text-color: rgba(255, 255, 255, 0.87);
  --m3e-snackbar-supporting-text-font-size: 0.875rem;
  --m3e-snackbar-supporting-text-font-weight: 400;
  --m3e-snackbar-supporting-text-line-height: 1.25rem;
  --m3e-snackbar-supporting-text-tracking: 0.0178571429em;
  // the surface stays dark in both themes, so the action needs the light tone of the primary color
  --m3e-snackbar-action-text-color: var(--md-sys-color-inverse-primary);
  box-shadow:
    0 3px 5px -1px rgba(0, 0, 0, 0.2),
    0 6px 10px 0 rgba(0, 0, 0, 0.14),
    0 1px 18px 0 rgba(0, 0, 0, 0.12);
  border-radius: 4px;
  z-index: 9000;
}

// the popover polyfill (WebViews before Chrome 114) marks open popovers with a class instead of
// :popover-open, which m3e's shadow styles can't see; mirror their open state here
m3e-snackbar.\:popover-open {
  visibility: visible;
  opacity: 1;
  transform: scaleY(1);
}

body.dark-mode m3e-snackbar {
  --m3e-snackbar-action-text-color: var(--md-sys-color-primary);
}

@media (max-width: 480px) {
  m3e-snackbar {
    --m3e-snackbar-min-width: calc(100vw - 16px);
    --m3e-snackbar-max-width: calc(100vw - 16px);
  }
}
</style>