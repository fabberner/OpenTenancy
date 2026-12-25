import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  Injectable,
  inject,
  OnInit,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  PaperlessExportResponse,
  getCurrentPaperlessExport,
  retryPaperlessExport,
} from '../../api';

/** How often a running export is looked at. */
const POLL_MS = 5000;

/**
 * The export to Paperless-ngx running now or finished in the last minutes (requirement 169), shared by the pages that
 * start one; looks again every few seconds while documents are open.
 */
@Injectable({ providedIn: 'root' })
export class PaperlessExportTracker {
  private readonly api = inject(Api);
  private timer: ReturnType<typeof setTimeout> | null = null;
  readonly current = signal<PaperlessExportResponse | null>(null);

  /** An export just started: shown at once, then followed. */
  started(exportResponse: PaperlessExportResponse): void {
    this.current.set(exportResponse);
    this.schedule();
  }

  /** Loads the current export (e.g. when a page opens) and follows it while it runs. */
  async refresh(): Promise<void> {
    try {
      const found = await this.api.invoke(getCurrentPaperlessExport);
      // 204 without an export; anything else than an export is ignored as well.
      this.current.set(found && typeof found.open === 'number' ? found : null);
    } catch {
      this.current.set(null);
    }
    this.schedule();
  }

  async retry(): Promise<void> {
    const running = this.current();
    if (!running) {
      return;
    }
    this.current.set(await this.api.invoke(retryPaperlessExport, { id: running.id }));
    this.schedule();
  }

  stop(): void {
    if (this.timer) {
      clearTimeout(this.timer);
      this.timer = null;
    }
  }

  private schedule(): void {
    this.stop();
    if ((this.current()?.open ?? 0) > 0) {
      this.timer = setTimeout(() => void this.refresh(), POLL_MS);
    }
  }
}

/**
 * The banner of a running or just finished export (requirement 169): "Sending 12 documents to Paperless …", then the
 * result with the documents that failed and "Try again".
 */
@Component({
  selector: 'ot-paperless-export-progress',
  imports: [MatButtonModule, MatIconModule, MatProgressBarModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (tracker.current(); as e) {
      <section
        class="banner"
        role="status"
        data-testid="paperless-export-progress"
        *transloco="let t; read: 'paperless.export'"
      >
        @if (e.open > 0) {
          <p>
            <mat-icon>cloud_upload</mat-icon>
            {{ t('sending', { done: e.sent + e.failed, count: e.total - e.skipped }) }}
          </p>
          <mat-progress-bar
            mode="determinate"
            [value]="(100 * (e.sent + e.failed)) / max(1, e.total - e.skipped)"
          />
        } @else {
          <p data-testid="paperless-export-result">
            <mat-icon>{{ e.failed ? 'error' : 'check_circle' }}</mat-icon>
            {{ t('result', { sent: e.sent, failed: e.failed, skipped: e.skipped }) }}
          </p>
          @if (e.failures?.length) {
            <ul class="failures" data-testid="paperless-export-failures">
              @for (f of e.failures; track f.documentId) {
                <li>{{ f.fileName }} – {{ t('failure.' + failure(f.problem)) }}</li>
              }
            </ul>
            <button
              matButton="outlined"
              type="button"
              data-testid="paperless-export-retry"
              (click)="tracker.retry()"
            >
              <mat-icon>refresh</mat-icon>{{ t('retry') }}
            </button>
          }
        }
      </section>
    }
  `,
  styles: `
    .banner {
      padding: var(--ot-space-2) var(--ot-space-4);
      margin-bottom: var(--ot-space-3);
      border-radius: 12px;
      background: var(--mat-sys-surface-container);
    }
    p {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      margin: var(--ot-space-1) 0 var(--ot-space-2);
    }
    .failures {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PaperlessExportProgress implements OnInit {
  protected readonly tracker = inject(PaperlessExportTracker);
  protected readonly max = Math.max;

  /** The text key of a problem: REFUSED_… share one text, unknown codes the general one. */
  protected failure(problem: string | undefined | null): string {
    if (problem?.startsWith('REFUSED')) {
      return 'REFUSED';
    }
    return problem && ['NOT_CONSUMED', 'NOT_FOUND', 'TIMEOUT', 'DELETED'].includes(problem)
      ? problem
      : 'OTHER';
  }

  constructor() {
    inject(DestroyRef).onDestroy(() => this.tracker.stop());
  }

  ngOnInit(): void {
    void this.tracker.refresh();
  }
}
