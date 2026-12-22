import { Injectable, signal } from '@angular/core';

export interface ConfirmOptions {
  title: string;
  message: string;
  confirmLabel?: string;
  cancelLabel?: string;
  danger?: boolean;
}

interface PendingConfirm extends ConfirmOptions {
  resolve: (value: boolean) => void;
}

/**
 * Promise-based replacement for window.confirm. Only one dialog is open at a time; opening a new
 * one resolves the previous one as cancelled so no caller waits forever.
 */
@Injectable({ providedIn: 'root' })
export class ConfirmService {

  readonly pending = signal<PendingConfirm | null>(null);

  ask(options: ConfirmOptions): Promise<boolean> {
    return new Promise<boolean>(resolve => {
      this.pending()?.resolve(false);
      this.pending.set({ ...options, resolve });
    });
  }

  answer(value: boolean): void {
    const current = this.pending();
    this.pending.set(null);
    current?.resolve(value);
  }
}
