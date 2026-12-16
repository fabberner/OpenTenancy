import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  checkPaperlessConnection,
  getPaperlessConnection,
  getPaperlessStatus,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PaperlessSettingsSection } from './paperless-settings-section';

describe('PaperlessSettingsSection', () => {
  async function render(connected: boolean, checkFails = false) {
    const connection = {
      connected,
      baseUrl: connected ? 'https://paperless.example.org' : undefined,
      serverVersion: connected ? '3.5.1' : undefined,
      inboxTag: 'opentenancy',
      filedTag: 'opentenancy-übernommen',
      ignoredTag: 'opentenancy-ignoriert',
      invoiceNumberField: 'Rechnungsnummer',
      amountField: 'Betrag',
      version: connected ? 1 : undefined,
    };
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === getPaperlessConnection
          ? Promise.resolve(connection)
          : fn === getPaperlessStatus
            ? Promise.resolve({ connected })
            : fn === checkPaperlessConnection && checkFails
              ? Promise.reject(
                  new HttpErrorResponse({ status: 409, error: { code: 'PAPERLESS_CONNECTION' } }),
                )
              : Promise.resolve({ apiVersion: 10, missingTags: [] }),
      ),
    };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of(undefined) })) };
    await TestBed.configureTestingModule({
      imports: [PaperlessSettingsSection, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    })
      .overrideProvider(MatDialog, { useValue: dialog })
      .compileComponents();
    const fixture = TestBed.createComponent(PaperlessSettingsSection);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api, dialog };
  }

  it('offers to connect when there is no connection', async () => {
    const { byTestId, dialog } = await render(false);
    expect(byTestId('paperless-state')).toBeNull();
    byTestId('paperless-connect')?.click();
    expect(dialog.open).toHaveBeenCalled();
  });

  it('shows the connection and the problem of a failed check', async () => {
    const { fixture, byTestId, api } = await render(true, true);
    expect(byTestId('paperless-state')?.textContent).toContain('https://paperless.example.org');
    expect(byTestId('paperless-state')?.textContent).toContain('Paperless-ngx 3.5.1');
    byTestId('paperless-check')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(checkPaperlessConnection);
    expect(fixture.nativeElement.textContent).toContain('could not be reached');
  });
});
