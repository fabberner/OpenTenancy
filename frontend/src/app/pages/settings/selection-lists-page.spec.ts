import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import { Api, listSelectionLists, updateSelectionList } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { SelectionListsPage, TITLE_PATTERN } from './selection-lists-page';
import { isDisabled } from '../../../testing/disabled';

describe('SelectionListsPage', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(canEdit = true) {
    api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listSelectionLists
            ? {
                lists: [
                  { list: 'SALUTATION', entries: ['MR', 'MS', 'DIVERSE', 'NONE'] },
                  { list: 'ACADEMIC_TITLE', entries: ['Dr.', 'Prof.'], version: 2 },
                  { list: 'COUNTRY', entries: ['DE', 'AT'] },
                ],
                countryCodes: ['AT', 'CH', 'DE', 'FR'],
              }
            : fn === updateSelectionList
              ? (() => {
                  const call = api.invoke.mock.calls.at(-1)![1] as {
                    list: string;
                    body: { entries: string[]; version?: number };
                  };
                  return {
                    list: call.list,
                    entries: call.body.entries,
                    version: (call.body.version ?? 0) + 1,
                  };
                })()
              : {},
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [SelectionListsPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: CurrentUserService, useValue: { canEditSelectionLists: signal(canEdit) } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SelectionListsPage);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const texts = (id: string) =>
      Array.from(byTestId(id)!.querySelectorAll('[matListItemTitle]')).map((e) =>
        e.textContent!.trim(),
      );
    return { fixture, byTestId, texts };
  }

  it('hides salutations at once, keeping their fixed order, without version for the defaults', async () => {
    const { fixture, byTestId } = await render();

    byTestId('salutation-DIVERSE')!.querySelector('input')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateSelectionList, {
      list: 'SALUTATION',
      body: { entries: ['MR', 'MS', 'NONE'] },
    });
    expect(feedback.saved).toHaveBeenCalled();
  });

  it('saves each added and removed title at once with the version it got (requirement 131)', async () => {
    const { fixture, byTestId, texts } = await render();
    const input = byTestId('title-new') as HTMLInputElement;

    input.value = 'Dr. med.';
    input.dispatchEvent(new Event('input'));
    byTestId('title-add')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateSelectionList, {
      list: 'ACADEMIC_TITLE',
      body: { entries: ['Dr.', 'Prof.', 'Dr. med.'], version: 2 },
    });
    expect(feedback.saved).toHaveBeenCalled();
    input.value = 'Prof.';
    input.dispatchEvent(new Event('input'));
    byTestId('title-add')!.click();
    await fixture.whenStable();
    expect(byTestId('title-error')?.textContent).toContain('already in the list');

    byTestId('remove-ACADEMIC_TITLE-0')!.click();
    await fixture.whenStable();
    expect(texts('entries-ACADEMIC_TITLE')).toEqual(['Prof.', 'Dr. med.']);
    expect(api.invoke).toHaveBeenLastCalledWith(updateSelectionList, {
      list: 'ACADEMIC_TITLE',
      body: { entries: ['Prof.', 'Dr. med.'], version: 3 },
    });
  });

  it('shows the frequent countries by name', async () => {
    const { texts } = await render();

    expect(texts('entries-COUNTRY')).toEqual(['Germany (DE)', 'Austria (AT)']);
  });

  it('shows the lists without actions to users who may not change them', async () => {
    const { byTestId } = await render(false);

    expect(byTestId('title-new')).toBeNull();
    expect(byTestId('remove-COUNTRY-0')).toBeNull();
    expect(isDisabled(byTestId('salutation-MR')!.querySelector('input'))).toBe(true);
  });

  it('accepts titles like the backend', () => {
    for (const valid of ['Dr.', 'Prof. Dr.-Ing.', 'Dipl.-Kfm. (FH)']) {
      expect(TITLE_PATTERN.test(valid)).toBe(true);
    }
    for (const invalid of ['', '<b>', '.Dr', 'x'.repeat(51)]) {
      expect(TITLE_PATTERN.test(invalid)).toBe(false);
    }
  });
});
