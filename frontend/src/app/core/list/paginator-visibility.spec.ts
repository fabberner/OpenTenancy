import { ChangeDetectionStrategy, Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatPaginatorModule } from '@angular/material/paginator';

import { PaginatorVisibility } from './paginator-visibility';

@Component({
  imports: [MatPaginatorModule, PaginatorVisibility],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<mat-paginator
    [length]="length()"
    [pageIndex]="pageIndex()"
    [pageSize]="20"
    [pageSizeOptions]="[20, 50, 100]"
  />`,
})
class Host {
  readonly length = signal(0);
  readonly pageIndex = signal(0);
}

describe('PaginatorVisibility', () => {
  async function render(length: number, pageIndex = 0) {
    TestBed.configureTestingModule({ imports: [Host] });
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.length.set(length);
    fixture.componentInstance.pageIndex.set(pageIndex);
    fixture.detectChanges();
    await fixture.whenStable();
    const element = fixture.nativeElement.querySelector('mat-paginator') as HTMLElement;
    return { fixture, element };
  }

  it('hides the navigation of an empty list', async () => {
    const { element } = await render(0);
    expect(element.style.display).toBe('none');
  });

  it('hides it while all items fit on one page', async () => {
    const { element } = await render(20);
    expect(element.style.display).toBe('none');
  });

  it('shows it when there is more than one page', async () => {
    const { element } = await render(21);
    expect(element.style.display).toBe('');
  });

  it('keeps it on a later page', async () => {
    const { element } = await render(5, 1);
    expect(element.style.display).toBe('');
  });

  it('shows it again when the list grows', async () => {
    const { fixture, element } = await render(3);
    fixture.componentInstance.length.set(40);
    fixture.detectChanges();
    expect(element.style.display).toBe('');
  });
});
