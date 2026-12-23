import { TestBed } from '@angular/core/testing';
import { FileDropComponent } from './file-drop.component';

describe('Document uploads', () => {
  for (const name of ['note.pdf', 'Letter.DOC', 'Contract.docx', 'fake.docx.exe']) {
    it('checks the final extension of ' + name, () => {
      const fixture = TestBed.createComponent(FileDropComponent);
      const files: File[] = [];
      fixture.componentInstance.fileSelected.subscribe(file => files.push(file));
      fixture.detectChanges();
      const picker = fixture.nativeElement.querySelector('input') as HTMLInputElement;
      Object.defineProperty(picker, 'files', { value: [new File(['sample'], name)] });
      picker.dispatchEvent(new Event('change'));
      expect(files.map(f => f.name)).toEqual(name.endsWith('exe') ? [] : [name]);
    });
  }
});
