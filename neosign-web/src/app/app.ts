import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

import { ConfirmHostComponent } from './shared/ui/confirm-host.component';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, ConfirmHostComponent],
  template: `<router-outlet></router-outlet><ns-confirm-host />`
})
export class App {
}
