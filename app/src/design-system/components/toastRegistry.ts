import type { ReactNode } from "react";

export type ToastVariant = "info" | "success" | "warning" | "error" | "neutral";

export type ToastPosition =
  | "top"
  | "top-center"
  | "top-right"
  | "top-left"
  | "bottom"
  | "bottom-center"
  | "bottom-right"
  | "bottom-left";

/** How long each variant stays on screen (ms). Errors stay longer and always have a close button. */
export const TOAST_DURATION: Record<ToastVariant, number> = {
  success: 4000,
  info: 4000,
  neutral: 4000,
  warning: 6000,
  error: 8000,
};

export type ToastAction = {
  label: string;
  onClick: () => void;
};

export type ToastItem = {
  id: string;
  variant: ToastVariant;
  title?: string;
  description?: string;
  content?: ReactNode;
  action?: ToastAction;
  showAction?: boolean;
  alertDuration?: number;
  onDismiss?: () => void;
  popup?: boolean;
  position?: ToastPosition;
};

export type ToastListener = (toasts: ToastItem[]) => void;

class ToastRegistry {
  private toasts: ToastItem[] = [];
  private listeners: Set<ToastListener> = new Set();
  private nextId = 1;
  private hosts = 0;

  /** A ToastHost registers itself so notices know there is somewhere to pop up. */
  public registerHost(): () => void {
    this.hosts += 1;
    return () => {
      this.hosts -= 1;
    };
  }

  public hasHost(): boolean {
    return this.hosts > 0;
  }

  public get(): ToastItem[] {
    return [...this.toasts];
  }

  public subscribe(listener: ToastListener): () => void {
    this.listeners.add(listener);
    listener(this.get());
    return () => {
      this.listeners.delete(listener);
    };
  }

  private notify() {
    const current = this.get();
    for (const listener of this.listeners) {
      listener(current);
    }
  }

  public show(options: Omit<ToastItem, "id"> & { id?: string }): string {
    // The same message already on screen is not shown twice (double submit, retry loops,
    // a hook and a page both reporting one failure).
    if (!options.id && !options.content) {
      const same = this.toasts.find((t) =>
        !t.content && t.variant === options.variant && t.title === options.title && t.description === options.description);
      if (same) return same.id;
    }
    const id = options.id ?? `toast-${Date.now()}-${this.nextId++}`;
    const item: ToastItem = {
      ...options,
      id,
      alertDuration: options.alertDuration ?? TOAST_DURATION[options.variant] ?? TOAST_DURATION.info,
    };

    // Keep up to 3 toasts active at once
    this.toasts = [...this.toasts.filter((t) => t.id !== id), item].slice(-3);
    this.notify();
    return id;
  }

  public hide(id?: string) {
    if (!id) {
      // Hide the latest
      this.toasts = this.toasts.slice(0, -1);
    } else {
      this.toasts = this.toasts.filter((t) => t.id !== id);
    }
    this.notify();
  }

  public clear() {
    this.toasts = [];
    this.notify();
  }
}

export const toastRegistry = new ToastRegistry();

/**
 * Convenient programmatic helper for triggering toasts anywhere in the application.
 * E.g. toast.success("Term locked", "The term is now frozen.");
 */
export const toast = {
  show: (options: Omit<ToastItem, "id"> & { id?: string }) =>
    toastRegistry.show({ popup: true, ...options }),
  success: (title: string, description?: string, options?: Partial<ToastItem>) =>
    toastRegistry.show({ variant: "success", title, description, popup: true, ...options }),
  error: (title: string, description?: string, options?: Partial<ToastItem>) =>
    toastRegistry.show({ variant: "error", title, description, popup: true, ...options }),
  warning: (title: string, description?: string, options?: Partial<ToastItem>) =>
    toastRegistry.show({ variant: "warning", title, description, popup: true, ...options }),
  info: (title: string, description?: string, options?: Partial<ToastItem>) =>
    toastRegistry.show({ variant: "info", title, description, popup: true, ...options }),
  neutral: (title: string, description?: string, options?: Partial<ToastItem>) =>
    toastRegistry.show({ variant: "neutral", title, description, popup: true, ...options }),
  dismiss: (id?: string) => toastRegistry.hide(id),
  clear: () => toastRegistry.clear(),
};
