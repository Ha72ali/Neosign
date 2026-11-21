
import { Component, OnInit, inject, signal } from '@angular/core';
import { HttpClient, provideHttpClient } from '@angular/common/http';
import { bootstrapApplication } from '@angular/platform-browser';

interface AppInfo {
  appName: string;
  appVersion: string;
  status: string;
}

@Component({
  selector: 'app-root',
  standalone: true,
  template: `
    <main class="dashboard">
      <header>
        <div class="brand">NeoSign</div>
        <span>NeotecX | Document Signing Platform</span>
      </header>

      <section class="content">
        <h1>NeoSign Dashboard</h1>
        <p>Application Foundation - Phase 1</p>

        <div class="card">
          <h2>Backend Connection</h2>

          @if (loading()) {
            <p>Connecting to backend...</p>
          } @else if (error()) {
            <p class="error">{{ error() }}</p>
          } @else if (appInfo()) {
            <p>
              <strong>Application:</strong>
              {{ appInfo()?.appName }}
            </p>
            <p>
              <strong>Version:</strong>
              {{ appInfo()?.appVersion }}
            </p>
            <p>
              <strong>Status:</strong>
              <span class="success">
                {{ appInfo()?.status }}
              </span>
            </p>
          }
        </div>
      </section>
    </main>
  `,
  styles: [`
    :host {
      font-family: Arial, sans-serif;
      color: #172b4d;
    }

    .dashboard {
      min-height: 100vh;
      background: #f4f7fb;
    }

    header {
      display: flex;
      justify-content: space-between;
      align-items: center;
      background: #102a43;
      color: white;
      padding: 20px 32px;
    }

    .brand {
      font-size: 24px;
      font-weight: bold;
    }

    .content {
      max-width: 1000px;
      margin: 60px auto;
      padding: 0 24px;
    }

    .card {
      background: white;
      padding: 28px;
      border-radius: 12px;
      margin-top: 24px;
      box-shadow: 0 4px 16px #00000012;
    }

    .success {
      color: #16803c;
      font-weight: bold;
    }

    .error {
      color: #b42318;
    }
  `]
})
export class App implements OnInit {
  private readonly http = inject(HttpClient);

  readonly appInfo = signal<AppInfo | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');

  ngOnInit(): void {
    this.http.get<AppInfo>('/api/v1/app-info')
      .subscribe({
        next: (data) => {
          this.appInfo.set(data);
          this.loading.set(false);
        },
        error: () => {
          this.error.set('Backend connection failed.');
          this.loading.set(false);
        }
      });
  }
}
