import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';

/**
 * A section of a report as a card (requirement 088): title, a short explanation, actions on the right (export) and
 * the charts and tables of the section.
 */
@Component({
  selector: 'ot-report-card',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section class="card" [attr.data-testid]="testId()">
      <header>
        <div class="intro">
          <h2>{{ title() }}</h2>
          @if (description()) {
            <p>{{ description() }}</p>
          }
        </div>
        <div class="actions"><ng-content select="[actions]" /></div>
      </header>
      <ng-content />
    </section>
  `,
  styles: `
    @use 'breakpoints' as bp;
    :host {
      display: block;
    }
    .card {
      padding: 20px var(--ot-space-5) var(--ot-space-5);
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-large);
      background: var(--mat-sys-surface);
      min-width: 0;
    }
    header {
      display: flex;
      align-items: flex-start;
      gap: var(--ot-space-3);
      margin-bottom: var(--ot-space-3);
    }
    .intro {
      flex: 1;
      min-width: 0;
    }
    h2 {
      margin: 0;
      font: var(--mat-sys-title-large);
    }
    p {
      margin: var(--ot-space-1) 0 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
      max-width: 72ch;
    }
    .actions:empty {
      display: none;
    }
    @include bp.phone {
      .card {
        padding: var(--ot-space-4);
      }
    }
    @media print {
      .card {
        break-inside: avoid;
      }
      .actions {
        display: none;
      }
    }
  `,
})
export class ReportCard {
  readonly title = input.required<string>();
  readonly description = input('');
  readonly testId = input<string>();
}

/** The direction of a key figure against the start of the period. */
export type Trend = 'up' | 'down' | 'flat';

/**
 * A key figure on top of a report (requirement 088): label, value and a detail such as the change against the start
 * of the period, and the value of the first earlier year when the reports compare. The trend is an icon plus text,
 * never colour alone; the figure stays in the text colour.
 */
@Component({
  selector: 'ot-kpi-tile',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="kpi" [attr.data-testid]="testId()">
      <span class="label">{{ label() }}</span>
      @if (loading()) {
        <span class="value placeholder" aria-hidden="true"></span>
      } @else {
        <span class="value">{{ value() }}</span>
      }
      @if (detail() && !loading()) {
        <span class="detail">
          @if (trend(); as direction) {
            <mat-icon aria-hidden="true">{{ icons[direction] }}</mat-icon>
          }
          {{ detail() }}
        </span>
      }
      @if (comparison() && !loading()) {
        <span class="detail comparison" [attr.data-testid]="testId() + '-comparison'">{{
          comparison()
        }}</span>
      }
    </div>
  `,
  styles: `
    :host {
      display: block;
      min-width: 0;
    }
    .kpi {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      height: 100%;
      box-sizing: border-box;
      padding: var(--ot-space-4) 20px;
      border-radius: var(--mat-sys-corner-large);
      background: var(--mat-sys-surface-container-low);
      border: 1px solid var(--mat-sys-outline-variant);
    }
    .label {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-large);
    }
    .value {
      font: var(--mat-sys-headline-medium);
      color: var(--mat-sys-on-surface);
      font-variant-numeric: tabular-nums;
    }
    .placeholder {
      display: block;
      width: 60%;
      height: 36px;
      border-radius: var(--mat-sys-corner-small);
      background: var(--mat-sys-surface-container-high);
    }
    .detail {
      display: inline-flex;
      align-items: center;
      gap: var(--ot-space-1);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .detail mat-icon {
      width: 18px;
      height: 18px;
      font-size: 18px;
    }
  `,
})
export class KpiTile {
  readonly label = input.required<string>();
  readonly value = input.required<string>();
  readonly detail = input('');
  readonly trend = input<Trend | null>(null);
  /** The value of the first earlier year of the comparison, e.g. "2025: 4.2 %" (decision 609). */
  readonly comparison = input('');
  readonly loading = input(false);
  readonly testId = input<string>();
  protected readonly icons: Record<Trend, string> = {
    up: 'trending_up',
    down: 'trending_down',
    flat: 'trending_flat',
  };
}

/** A period of whole months for the reports (YYYY-MM); either end may be empty. */
export interface MonthPeriod {
  readonly from: string | null;
  readonly to: string | null;
}

/** Chooses a custom period of months with two month pickers. */
@Component({
  selector: 'ot-report-period-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MonthField,
    MonthPicker,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'reports'">
      <h2 mat-dialog-title>{{ t('periods.custom') }}</h2>
      <mat-dialog-content>
        <form
          data-unsaved-ignore
          [formGroup]="form"
          class="period"
          id="report-period-form"
          (ngSubmit)="apply()"
        >
          <mat-form-field otMonthField>
            <mat-label>{{ t('from') }}</mat-label>
            <input matInput [matDatepicker]="fromPicker" formControlName="from" data-testid="report-from" />
            <mat-datepicker-toggle matIconSuffix [for]="fromPicker" />
            <mat-datepicker #fromPicker otMonthPicker />
          </mat-form-field>
          <mat-form-field otMonthField>
            <mat-label>{{ t('to') }}</mat-label>
            <input matInput [matDatepicker]="toPicker" formControlName="to" data-testid="report-to" />
            <mat-datepicker-toggle matIconSuffix [for]="toPicker" />
            <mat-datepicker #toPicker otMonthPicker />
          </mat-form-field>
        </form>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
        <button
          matButton="filled"
          type="submit"
          form="report-period-form"
          data-testid="report-period-apply"
        >
          {{ t('apply') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .period {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-4);
      padding-top: var(--ot-space-2);
    }
  `,
})
export class ReportPeriodDialog {
  private readonly data = inject<MonthPeriod>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<ReportPeriodDialog, MonthPeriod>>(MatDialogRef);
  protected readonly form = new FormGroup({
    from: new FormControl<string | null>(this.data.from),
    to: new FormControl<string | null>(this.data.to),
  });

  protected apply(): void {
    const month = (value: string | null) => (value ? value.slice(0, 7) : null);
    const from = month(this.form.value.from ?? null);
    const to = month(this.form.value.to ?? null);
    // A reversed period is swapped rather than rejected.
    this.ref.close(from && to && from > to ? { from: to, to: from } : { from, to });
  }
}
