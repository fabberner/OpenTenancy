import { Directive, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DateAdapter } from '@angular/material/core';
import { MatDatepicker } from '@angular/material/datepicker';

import { IsoMonthAdapter } from './iso-date-adapter';

/**
 * Put on the `mat-form-field` of a month field: its input and picker use months ("2030-03") instead of days. The
 * `mat-datepicker` gets `otMonthPicker`, which starts with the years and closes when a month is chosen.
 */
@Directive({
  selector: '[otMonthField]',
  providers: [{ provide: DateAdapter, useClass: IsoMonthAdapter }],
})
export class MonthField {}

@Directive({ selector: 'mat-datepicker[otMonthPicker]' })
export class MonthPicker {
  constructor() {
    const picker = inject<MatDatepicker<string>>(MatDatepicker);
    picker.startView = 'multi-year';
    picker.monthSelected.pipe(takeUntilDestroyed()).subscribe((month) => {
      picker.select(month);
      picker.close();
    });
  }
}
