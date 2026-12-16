import { ChangeDetectionStrategy, Component, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { saveFile } from '../files/save-file';
import { SaveFeedback } from '../forms/save-feedback.service';

export type ExportFormat = 'XLSX' | 'CSV';

/**
 * Loads an export in a format and language (requirement 069). The generated client types binary answers as string,
 * but HttpClient delivers a Blob (responseType blob).
 */
export type Exporter = (format: ExportFormat, language: string) => Promise<Blob | string>;

/** File name of an export, e.g. rent-roll_2026-11-28.xlsx. */
export function exportFileName(name: string, format: ExportFormat, today = new Date()): string {
  const day = today.toISOString().slice(0, 10);
  return `${name}_${day}.${format === 'XLSX' ? 'xlsx' : 'csv'}`;
}

/**
 * "Export" with Excel and CSV (requirement 069): the backend builds the file from the same query as the screen, so
 * screen and file never differ. Shown only to users with REPORT_EXPORT (the parent decides).
 */
@Component({
  selector: 'ot-export-button',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <button
        matButton
        type="button"
        [matMenuTriggerFor]="menu"
        [disabled]="busy()"
        [attr.data-testid]="testId()"
      >
        <mat-icon>download</mat-icon>
        {{ t('export.button') }}
      </button>
      <mat-menu #menu="matMenu">
        <button
          mat-menu-item
          type="button"
          (click)="run('XLSX')"
          [attr.data-testid]="testId() + '-xlsx'"
        >
          {{ t('export.excel') }}
        </button>
        <button
          mat-menu-item
          type="button"
          (click)="run('CSV')"
          [attr.data-testid]="testId() + '-csv'"
        >
          {{ t('export.csv') }}
        </button>
      </mat-menu>
    </ng-container>
  `,
})
export class ExportButton {
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);

  readonly exporter = input.required<Exporter>();
  /** File name without date and extension. */
  readonly fileName = input.required<string>();
  readonly testId = input('export');

  protected readonly busy = signal(false);

  protected async run(format: ExportFormat): Promise<void> {
    this.busy.set(true);
    try {
      const file = await this.exporter()(format, this.transloco.getActiveLang());
      saveFile(
        file instanceof Blob ? file : new Blob([file]),
        exportFileName(this.fileName(), format),
      );
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.busy.set(false);
    }
  }
}
