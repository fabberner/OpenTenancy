import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatTableModule } from '@angular/material/table';

import { PhoneCards, markPhoneCards } from './phone-cards';

@Component({
  imports: [MatTableModule, PhoneCards],
  template: `
    <table mat-table otPhoneCards="name" [phoneHidden]="['size']" [dataSource]="rows()">
      <ng-container matColumnDef="name">
        <th mat-header-cell *matHeaderCellDef>Name</th>
        <td mat-cell *matCellDef="let r">{{ r.name }}</td>
      </ng-container>
      <ng-container matColumnDef="city">
        <th mat-header-cell *matHeaderCellDef>City</th>
        <td mat-cell *matCellDef="let r">{{ r.city }}</td>
      </ng-container>
      <ng-container matColumnDef="size">
        <th mat-header-cell *matHeaderCellDef>Size</th>
        <td mat-cell *matCellDef="let r">{{ r.size }}</td>
      </ng-container>
      <tr mat-header-row *matHeaderRowDef="columns"></tr>
      <tr mat-row *matRowDef="let r; columns: columns"></tr>
    </table>
  `,
})
class Host {
  readonly rows = signal([{ name: 'Ahornweg 5', city: 'Berlin', size: '3' }]);
  readonly columns = ['name', 'city', 'size'];
}

describe('phone cards (requirement 118)', () => {
  it('labels the cells with their column, marks the title and the hidden columns', async () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    await fixture.whenStable();
    const table = (fixture.nativeElement as HTMLElement).querySelector('table')!;

    expect(table.classList).toContain('ot-phone-cards');
    const [name, city, size] = Array.from(table.querySelectorAll('td'));
    expect(name.classList).toContain('ot-card-title');
    expect(name.getAttribute('data-label')).toBe('');
    expect(city.getAttribute('data-label')).toBe('City');
    expect(size.classList).toContain('ot-card-hidden');
    expect(city.getAttribute('role')).toBe('cell');
    expect(table.querySelector('tr.mat-mdc-row')?.getAttribute('role')).toBe('row');
  });

  it('follows new rows', async () => {
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.componentInstance.rows.update((rows) => [
      ...rows,
      { name: 'Lindenhof', city: 'Potsdam', size: '12' },
    ]);
    fixture.detectChanges();
    await fixture.whenStable();
    // The MutationObserver runs as a microtask after the rows changed.
    await new Promise((resolve) => setTimeout(resolve));

    const cities = Array.from(
      (fixture.nativeElement as HTMLElement).querySelectorAll('td.mat-column-city'),
    );
    expect(cities.map((cell) => cell.getAttribute('data-label'))).toEqual(['City', 'City']);
  });

  it('keeps cells of unknown columns untouched', () => {
    const table = document.createElement('table');
    table.innerHTML = '<tr><td>plain</td></tr>';
    markPhoneCards(table, 'name', []);
    expect(table.querySelector('td')?.hasAttribute('data-label')).toBe(false);
  });

  it('reads the columns of a plain table from data-column of its header (requirement 196)', () => {
    const table = document.createElement('table');
    table.innerHTML = `
      <thead><tr><th data-column="lender">Lender</th><th data-column="type">Type</th><th data-column="rate">Rate</th></tr></thead>
      <tbody><tr><td>Sparkasse</td><td>Annuity</td><td>3.1 %</td></tr></tbody>
      <tfoot><tr><td colspan="2">Sum</td><td>3.1 %</td></tr></tfoot>`;
    markPhoneCards(table, 'lender', ['type']);

    const [lender, type, rate] = Array.from(table.querySelectorAll('tbody td'));
    expect(lender.classList).toContain('ot-card-title');
    expect(type.classList).toContain('ot-card-hidden');
    expect(rate.getAttribute('data-label')).toBe('Rate');
    // A row with merged cells keeps its cells without labels.
    expect(table.querySelector('tfoot td')?.hasAttribute('data-label')).toBe(false);
  });
});
