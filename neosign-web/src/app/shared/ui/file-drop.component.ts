import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';

import { IconComponent } from './icon.component';

/** Drag-and-drop or keyboard-accessible PDF picker. Validates type and size before emitting. */
@Component({
  selector: 'ns-file-drop',
  standalone: true,
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="file-drop" [class.file-drop--over]="over()" [class.file-drop--disabled]="disabled()"
         (dragover)="onDragOver($event)" (dragleave)="over.set(false)" (drop)="onDrop($event)">
      <ns-icon name="file-plus" />
      <p class="file-drop__title">{{ title() }}</p>
      <p class="file-drop__hint">{{ hint() }}</p>
      <button type="button" class="btn btn--ghost" [disabled]="disabled()" (click)="picker.click()">
        Choose file
      </button>
      <input #picker type="file" accept="application/pdf,.pdf,.doc,.docx" class="visually-hidden" tabindex="-1"
             [attr.aria-label]="'PDF or Word file to upload'" (change)="onPick($event)" />
    </div>
    @if (error()) {
      <p class="field-error" role="alert">{{ error() }}</p>
    }
  `
})
export class FileDropComponent {
  readonly title = input('Drop a PDF or Word file here');
  readonly maxBytes = input(20 * 1024 * 1024);
  readonly disabled = input(false);
  readonly hint = computed(() => `Word (.doc, .docx) up to 10 MB or PDF up to ${Math.round(this.maxBytes() / (1024 * 1024))} MB`);
  readonly fileSelected = output<File>();

  readonly over = signal(false);
  readonly error = signal('');

  onDragOver(event: DragEvent): void {
    if (this.disabled()) {
      return;
    }
    event.preventDefault();
    this.over.set(true);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    this.over.set(false);
    if (this.disabled()) {
      return;
    }
    const file = event.dataTransfer?.files?.[0];
    if (file) {
      this.accept(file);
    }
  }

  onPick(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (file) {
      this.accept(file);
    }
  }

  private accept(file: File): void {
    const isPdf = /\.pdf$/i.test(file.name);
    const word = /\.docx?$/i.test(file.name);
    if (!isPdf && !word) {
      this.error.set('Choose a PDF, DOC or DOCX file.');
      return;
    }
    if (file.size === 0) {
      this.error.set('The selected file is empty.');
      return;
    }
    if (file.size > (word ? Math.min(this.maxBytes(),10*1024*1024) : this.maxBytes())) {
      this.error.set('The file is larger than the upload limit.');
      return;
    }
    this.error.set('');
    this.fileSelected.emit(file);
  }
}
