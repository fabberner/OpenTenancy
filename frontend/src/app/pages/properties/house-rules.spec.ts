import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  HouseRulesDraftResponse,
  HouseRulesForm,
  createHouseRules,
  deleteHouseRules,
  previewHouseRules,
  proposeHouseRules,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { HouseRulesSection } from './house-rules-section';
import { HouseRulesDialog, HouseRulesDialogData, houseRulesForm } from './house-rules-dialog';

const FORM = {
  quietNightFrom: '22:00',
  quietNightTo: '06:00',
  middayRest: false,
  cleaning: 'SERVICE',
  winterService: 'NONE',
  wasteLocation: '  ',
  wasteSeparation: true,
  balconyDrying: true,
  grilling: 'ELECTRIC_ONLY',
  frontDoorLockedAtNight: true,
  caretaker: 'Herr Krause',
} as HouseRulesForm;

const PROPOSAL: HouseRulesDraftResponse = {
  form: FORM,
  sections: [
    { title: 'Ruhezeiten', text: 'Nachtruhe ist von 22:00 bis 06:00 Uhr.\n\nSonntags Ruhe.' },
    { title: 'Müll', text: 'Bitte trennen.' },
  ],
  notes: ['Muster – keine Rechtsberatung.'],
};

describe('house rules (requirements 079, 173)', () => {
  it('leaves blank texts out of the details', () => {
    const form = houseRulesForm(FORM);

    expect(form).not.toHaveProperty('wasteLocation');
    expect(form).toMatchObject({ caretaker: 'Herr Krause', winterService: 'NONE' });
  });

  async function render(data: Partial<HouseRulesDialogData> = {}, confirmed = true) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === proposeHouseRules ? PROPOSAL : fn === previewHouseRules ? new Blob() : {},
        ),
      ),
    };
    const close = vi.fn();
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(confirmed) })) };
    TestBed.configureTestingModule({
      imports: [HouseRulesDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { propertyId: 7, form: FORM, currentFrom: '2026-01-01', ...data },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    // MatDialogModule of the component brings its own MatDialog.
    TestBed.overrideProvider(MatDialog, { useValue: dialog });
    const fixture = TestBed.createComponent(HouseRulesDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = <T extends HTMLElement = HTMLElement>(id: string) =>
      element.querySelector<T>(`[data-testid="${id}"]`);
    const settle = async () => {
      await fixture.whenStable();
      await new Promise((resolve) => setTimeout(resolve, 0));
      fixture.detectChanges();
      await fixture.whenStable();
    };
    const type = async (id: string, value: string) => {
      const field = byTestId<HTMLInputElement | HTMLTextAreaElement>(id)!;
      field.value = value;
      field.dispatchEvent(new Event('input'));
      await settle();
    };
    return { fixture, api, close, dialog, byTestId, settle, type };
  }

  it('writes the sample from the details and saves the edited text', async () => {
    const { api, close, byTestId, settle, type } = await render();
    expect(byTestId('hr-night-from')).not.toBeNull();

    byTestId('hr-next')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(proposeHouseRules, {
      propertyId: 7,
      body: { form: expect.not.objectContaining({ wasteLocation: expect.anything() }) },
    });
    // The note "Sample" is shown in the editor (decision 463).
    expect(byTestId('hr-notes')?.textContent).toContain('Muster – keine Rechtsberatung.');
    expect(byTestId<HTMLInputElement>('hr-section-title-0')!.value).toBe('Ruhezeiten');

    await type('hr-section-title-0', 'Ruhezeiten im Lindenhof');
    await type('hr-section-text-1', 'Abstellen:\n- im Keller');
    byTestId('hr-section-add')!.click();
    await settle();
    await type('hr-section-title-2', 'Fahrräder ');
    await type('hr-section-text-2', ' Nur im Keller. ');

    byTestId('hr-save')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(createHouseRules, {
      propertyId: 7,
      body: expect.objectContaining({
        sections: [
          { title: 'Ruhezeiten im Lindenhof', text: PROPOSAL.sections[0].text },
          { title: 'Müll', text: 'Abstellen:\n- im Keller' },
          { title: 'Fahrräder', text: 'Nur im Keller.' },
        ],
      }),
    });
    expect(close).toHaveBeenCalledWith(true);
  });

  it('needs a heading per section and moves and deletes sections', async () => {
    const { api, byTestId, settle, type } = await render();
    byTestId('hr-next')!.click();
    await settle();

    await type('hr-section-title-1', '  ');
    byTestId('hr-save')!.click();
    await settle();
    expect(api.invoke).not.toHaveBeenCalledWith(createHouseRules, expect.anything());

    await type('hr-section-title-1', 'Abfall');
    (
      byTestId('hr-section-1')!.querySelector('button[aria-label="Move up"]') as HTMLElement
    ).click();
    await settle();
    expect(byTestId<HTMLInputElement>('hr-section-title-0')!.value).toBe('Abfall');
    byTestId('hr-section-remove-1')!.click();
    await settle();
    expect(byTestId('hr-section-1')).toBeNull();
  });

  it('asks before going back when the text was changed', async () => {
    const { dialog, byTestId, settle, type } = await render({}, false);
    byTestId('hr-next')!.click();
    await settle();

    // Unchanged: back without asking.
    byTestId('hr-back')!.click();
    await settle();
    expect(dialog.open).not.toHaveBeenCalled();
    byTestId('hr-next')!.click();
    await settle();

    await type('hr-section-text-0', 'Eigener Text');
    byTestId('hr-back')!.click();
    await settle();
    expect(dialog.open).toHaveBeenCalled();
    // Not confirmed: the text stays.
    expect(byTestId<HTMLTextAreaElement>('hr-section-text-0')!.value).toBe('Eigener Text');
  });

  it('starts a revised version with its text (requirement 173)', async () => {
    const { api, byTestId, settle } = await render({
      draft: {
        ...PROPOSAL,
        sections: [{ title: 'Hausordnung 2025', text: 'Alter Text' }],
      },
    });

    expect(byTestId('hr-night-from')).toBeNull();
    expect(byTestId<HTMLInputElement>('hr-section-title-0')!.value).toBe('Hausordnung 2025');
    byTestId('hr-preview')!.click();
    await settle();
    expect(api.invoke).toHaveBeenCalledWith(previewHouseRules, {
      propertyId: 7,
      body: expect.objectContaining({
        sections: [{ title: 'Hausordnung 2025', text: 'Alter Text' }],
      }),
    });
    expect(api.invoke).not.toHaveBeenCalledWith(proposeHouseRules, expect.anything());
  });
});

describe('versions of the house rules', () => {
  it('cannot be deleted a second time before the list is loaded again', async () => {
    const versions = [
      { id: 2, validFrom: '2026-12-01', current: true },
      { id: 1, validFrom: '2025-01-01', current: false },
    ];
    let reloaded: (value: unknown) => void = () => undefined;
    let loads = 0;
    const invoke = vi.fn((fn: unknown) => {
      if (fn === deleteHouseRules) {
        return Promise.resolve();
      }
      loads++;
      return loads === 1
        ? Promise.resolve({ form: FORM, versions })
        : new Promise((resolve) => (reloaded = resolve));
    });
    await TestBed.configureTestingModule({
      imports: [HouseRulesSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: { invoke } },
        { provide: MatDialog, useValue: { open: () => ({ afterClosed: () => of(true) }) } },
        { provide: CurrentUserService, useValue: { canWriteLetters: () => true } },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(HouseRulesSection);
    fixture.componentRef.setInput('propertyId', 7);
    fixture.componentRef.setInput('canEdit', true);
    await fixture.whenStable();
    const button = () =>
      (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(
        '[data-testid="house-rules-delete"]',
      )!;
    expect(button().disabled).toBe(false);

    button().click();
    // The version is deleted, the list with it is still shown.
    await vi.waitFor(() => expect(loads).toBe(2));
    fixture.detectChanges();
    expect(button().disabled).toBe(true);

    reloaded({ form: FORM, versions: versions.slice(1) });
    await vi.waitFor(() => expect(button().disabled).toBe(false));
  });
});
