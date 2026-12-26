import { Injectable, signal } from '@angular/core';

export type ToastKind = 'info' | 'success' | 'warning' | 'error';

export interface Toast {
  readonly id: number;
  readonly kind: ToastKind;
  readonly message: string;
  readonly correlationId?: string;
}

/** Minimal signal-based toast store shown by the shell. */
@Injectable({ providedIn: 'root' })
export class NotificationService {
  private nextId = 1;
  private readonly _toasts = signal<readonly Toast[]>([]);
  readonly toasts = this._toasts.asReadonly();

  show(kind: ToastKind, message: string, correlationId?: string, autoDismissMs = 8000): number {
    const id = this.nextId++;
    this._toasts.update((list) => [...list, { id, kind, message, correlationId }]);
    if (autoDismissMs > 0) {
      setTimeout(() => this.dismiss(id), autoDismissMs);
    }
    return id;
  }

  error(message: string, correlationId?: string): number {
    return this.show('error', message, correlationId);
  }

  dismiss(id: number): void {
    this._toasts.update((list) => list.filter((t) => t.id !== id));
  }
}
