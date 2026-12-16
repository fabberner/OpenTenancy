import { BreakpointObserver } from '@angular/cdk/layout';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { translocoTesting } from '../../../testing/transloco-testing';
import { SearchField } from './search-field';

describe('search field', () => {
  function render(narrow: boolean) {
    const open = vi.fn();
    TestBed.configureTestingModule({
      imports: [SearchField, translocoTesting()],
      providers: [
        { provide: BreakpointObserver, useValue: { observe: () => of({ matches: narrow }) } },
        { provide: MatDialog, useValue: { open, openDialogs: [] } },
      ],
    });
    const fixture = TestBed.createComponent(SearchField);
    fixture.detectChanges();
    return { open, element: fixture.nativeElement as HTMLElement };
  }

  it('shows only a magnifier on phones (decision 507) and opens the search with it', async () => {
    const { open, element } = render(true);
    const button = element.querySelector<HTMLButtonElement>('[data-testid="search-open"]')!;
    expect(button.getAttribute('aria-label')).toBe('Search');
    expect(button.textContent?.trim()).toBe('search');
    button.click();
    await vi.waitFor(() => expect(open).toHaveBeenCalled());
    expect(open.mock.calls[0][1]).toMatchObject({ width: '100vw', height: '100dvh' });
  });

  it('shows the field with its placeholder and shortcut on wide screens', () => {
    const { element } = render(false);
    const button = element.querySelector('[data-testid="search-open"]')!;
    expect(button.querySelector('.placeholder')).not.toBeNull();
    expect(button.querySelector('kbd')?.textContent).toBe('/');
  });
});
