import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDatepickerModule } from '@angular/material/datepicker';
import { MatInputModule } from '@angular/material/input';
import { TranslocoService } from '@jsverse/transloco';

import { translocoTesting } from '../../../testing/transloco-testing';
import { IsoDateAdapter, IsoMonthAdapter } from './iso-date-adapter';
import { MonthField, MonthPicker } from './month-picker';

describe('IsoDateAdapter', () => {
  let adapter: IsoDateAdapter;
  let transloco: TranslocoService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [IsoDateAdapter, IsoMonthAdapter],
    });
    adapter = TestBed.inject(IsoDateAdapter);
    transloco = TestBed.inject(TranslocoService);
  });

  it('shows dates in the format of the UI language', () => {
    expect(adapter.format('2030-03-01', 'date')).toBe('01/03/2030');
    expect(adapter.format('2030-03-01', 'long')).toBe('1 March 2030');

    transloco.setActiveLang('de');
    expect(adapter.format('2030-03-01', 'date')).toBe('01.03.2030');
    expect(adapter.format('2030-03-01', 'monthYearLong')).toBe('März 2030');
    expect(adapter.getDayOfWeekNames('short')[1]).toBe('Mo');
    transloco.setActiveLang('en');
  });

  it('parses the language format and ISO, and rejects impossible dates', () => {
    expect(adapter.parse('01/03/2030')).toBe('2030-03-01');
    expect(adapter.parse('1.3.2030')).toBe('2030-03-01');
    expect(adapter.parse('2030-03-01')).toBe('2030-03-01');
    expect(adapter.parse('')).toBeNull();
    expect(adapter.isValid(adapter.parse('31.02.2030')!)).toBe(false);
    expect(adapter.isValid(adapter.parse('tomorrow')!)).toBe(false);
  });

  it('calculates with calendar days, months and years', () => {
    expect(adapter.addCalendarDays('2030-02-28', 1)).toBe('2030-03-01');
    expect(adapter.addCalendarDays('2030-03-01', -1)).toBe('2030-02-28');
    expect(adapter.addCalendarMonths('2030-01-31', 1)).toBe('2030-02-28');
    expect(adapter.addCalendarYears('2028-02-29', 1)).toBe('2029-02-28');
    expect(adapter.getNumDaysInMonth('2028-02-10')).toBe(29);
    // 1 March 2030 is a Friday; weeks start on Monday.
    expect(adapter.getDayOfWeek('2030-03-01')).toBe(5);
    expect(adapter.getFirstDayOfWeek()).toBe(1);
  });

  it('keeps empty fields empty, like the browser date input', () => {
    expect(adapter.deserialize('')).toBeNull();
    expect(adapter.deserialize('2030-03-01')).toBe('2030-03-01');
    expect(adapter.getValidDateOrNull('invalid')).toBe('');
  });

  it('handles months for month fields', () => {
    const months = TestBed.inject(IsoMonthAdapter);

    expect(months.format('2030-03', 'date')).toBe('03/2030');
    expect(months.parse('3/2030')).toBe('2030-03');
    expect(months.parse('2030-03')).toBe('2030-03');
    expect(months.isValid(months.parse('13/2030')!)).toBe(false);
    expect(months.createDate(2030, 2, 15)).toBe('2030-03');
    expect(months.addCalendarMonths('2030-12', 1)).toBe('2031-01');
  });
});

@Component({
  imports: [MatDatepickerModule, MatInputModule, ReactiveFormsModule, MonthField, MonthPicker],
  template: `
    <mat-form-field>
      <input matInput [matDatepicker]="day" [formControl]="date" data-testid="date" />
      <mat-datepicker #day />
    </mat-form-field>
    <mat-form-field otMonthField>
      <input matInput [matDatepicker]="month" [formControl]="start" data-testid="month" />
      <mat-datepicker #month otMonthPicker />
    </mat-form-field>
  `,
})
class DateFields {
  readonly date = new FormControl('2030-03-01', { nonNullable: true });
  readonly start = new FormControl('2030-03', { nonNullable: true });
}

describe('date fields', () => {
  it('show ISO values in the language format and write ISO values back', async () => {
    await TestBed.configureTestingModule({
      imports: [DateFields, translocoTesting()],
      providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }],
    }).compileComponents();
    const fixture = TestBed.createComponent(DateFields);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const input = (id: string) => element.querySelector<HTMLInputElement>(`[data-testid="${id}"]`)!;

    expect(input('date').value).toBe('01/03/2030');
    expect(input('month').value).toBe('03/2030');

    input('date').value = '15/04/2031';
    input('date').dispatchEvent(new Event('input'));
    input('month').value = '2031-05';
    input('month').dispatchEvent(new Event('input'));
    expect(fixture.componentInstance.date.value).toBe('2031-04-15');
    expect(fixture.componentInstance.start.value).toBe('2031-05');

    input('date').value = '';
    input('date').dispatchEvent(new Event('input'));
    expect(fixture.componentInstance.date.value).toBe('');
  });
});
