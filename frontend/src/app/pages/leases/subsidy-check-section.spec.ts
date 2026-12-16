import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { Api, SubsidyCheckResult, deleteSubsidyExemption, getSubsidyCheck } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { SubsidyCheckSection } from './subsidy-check-section';

describe('SubsidyCheckSection', () => {
  const feedback = { saved: vi.fn(), failed: vi.fn() };
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(result: SubsidyCheckResult, canEdit = true) {
    api = {
      invoke: vi.fn((fn: unknown) => Promise.resolve(fn === getSubsidyCheck ? result : null)),
    };
    await TestBed.configureTestingModule({
      imports: [SubsidyCheckSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: SaveFeedback, useValue: feedback },
        { provide: MatDialog, useValue: dialog },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(SubsidyCheckSection);
    fixture.componentRef.setInput('leaseId', 7);
    fixture.componentRef.setInput('canEdit', canEdit);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows nothing for leases without subsidized apartments', async () => {
    const { element } = await render({ subsidized: false, warnings: [] });
    expect(element.textContent?.trim()).toBe('');
  });

  it('shows the warnings and offers an exemption to editors only', async () => {
    const { byTestId } = await render({
      subsidized: true,
      warnings: ['WBS_HOUSEHOLD_TOO_SMALL', 'WBS_UNIT_TOO_LARGE'],
    });
    expect(byTestId('warning-WBS_HOUSEHOLD_TOO_SMALL')).not.toBeNull();
    expect(byTestId('warning-WBS_UNIT_TOO_LARGE')).not.toBeNull();
    expect(byTestId('subsidy-exemption-add')).not.toBeNull();

    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    byTestId('subsidy-exemption-add')!.click();
    expect(dialog.open).toHaveBeenCalled();
    await TestBed.inject(Api);
    expect(api.invoke).toHaveBeenCalledWith(getSubsidyCheck, { id: 7 });
  });

  it('hides the exemption button from readers', async () => {
    const { byTestId } = await render({ subsidized: true, warnings: ['WBS_MISSING'] }, false);
    expect(byTestId('warning-WBS_MISSING')).not.toBeNull();
    expect(byTestId('subsidy-exemption-add')).toBeNull();
  });

  it('removes an exemption after confirmation', async () => {
    const { fixture, byTestId } = await render({
      subsidized: true,
      warnings: [],
      exemption: { grantedOn: '2021-09-01', reason: 'Freistellung', version: 2 },
    });
    expect(byTestId('subsidy-exemption')!.textContent).toContain(
      'Exemption of the housing office of 01/09/2021: Freistellung',
    );

    dialog.open.mockReturnValue({ afterClosed: () => of(true) });
    byTestId('subsidy-exemption-delete')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deleteSubsidyExemption, { id: 7, version: 2 });
  });
});
