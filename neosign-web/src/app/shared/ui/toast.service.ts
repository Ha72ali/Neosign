import { Injectable, signal } from '@angular/core';

export type ToastKind = 'success' | 'error' | 'info';

export interface Toast {
  readonly id: number;
  readonly kind: ToastKind;
  readonly message: string;
}

/** Non-blocking notifications. Messages are announced through an aria-live region. */
@Injectable({ providedIn: 'root' })
export class ToastService {

  private nextId = 1;
  readonly toasts = signal<readonly Toast[]>([]);

  show(kind: ToastKind, message: string, durationMs = 5000): void {
    const id = this.nextId++;
    this.toasts.update(items => [...items, { id, kind, message }]);
    setTimeout(() => this.dismiss(id), durationMs);
  }

  success(message: string): void {
    this.show('success', message);
  }

  error(message: string): void {
    this.show('error', message, 8000);
  }

  dismiss(id: number): void {
    this.toasts.update(items => items.filter(item => item.id !== id));
  }
}
