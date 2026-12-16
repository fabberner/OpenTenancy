import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { of } from 'rxjs';

import {
  Api,
  PaperlessConnectionResponse,
  deletePaperlessConnection,
  savePaperlessConnection,
  testPaperlessConnection,
} from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { PaperlessConnectionDialog } from './paperless-connection-dialog';

const DEFAULTS: PaperlessConnectionResponse = {
  connected: false,
  inboxTag: 'opentenancy',
  filedTag: 'opentenancy-übernommen',
  ignoredTag: 'opentenancy-ignoriert',
  invoiceNumberField: 'Rechnungsnummer',
  amountField: 'Betrag',
};

describe('PaperlessConnectionDialog', () => {
  async function render(data: PaperlessConnectionResponse, failure?: string) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === testPaperlessConnection && failure
          ? Promise.reject(new HttpErrorResponse({ status: 409, error: { code: failure } }))
          : fn === testPaperlessConnection
            ? Promise.resolve({
                apiVersion: 10,
                serverVersion: '3.5.1',
                inboxDocuments: 3,
                missingTags: ['opentenancy-ignoriert'],
              })
            : Promise.resolve(
                fn === savePaperlessConnection ? { ...data, connected: true } : undefined,
              ),
      ),
    };
    const ref = { close: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [PaperlessConnectionDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: ref },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    })
      .overrideProvider(MatDialog, { useValue: { open: () => ({ afterClosed: () => of(true) }) } })
      .compileComponents();
    const fixture = TestBed.createComponent(PaperlessConnectionDialog);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    const type = (id: string, value: string) => {
      const input = byTestId(id) as HTMLInputElement;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    };
    return { fixture, byTestId, type, api, ref };
  }

  it('checks and saves a new connection with the default names', async () => {
    const { fixture, byTestId, type, api, ref } = await render(DEFAULTS);

    type('paperless-base-url', 'https://paperless.example.org/');
    type('paperless-token', 'abc123');
    fixture.detectChanges();
    byTestId('paperless-test')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    const result = byTestId('paperless-check-result')?.textContent ?? '';
    expect(result).toContain('Paperless-ngx 3.5.1 (API 10)');
    expect(result).toContain('3 documents are waiting');
    expect(result).toContain('opentenancy-ignoriert');

    byTestId('paperless-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(savePaperlessConnection, {
      body: {
        baseUrl: 'https://paperless.example.org/',
        token: 'abc123',
        inboxTag: 'opentenancy',
        filedTag: 'opentenancy-übernommen',
        ignoredTag: 'opentenancy-ignoriert',
        invoiceNumberField: 'Rechnungsnummer',
        amountField: 'Betrag',
      },
    });
    expect(ref.close).toHaveBeenCalledWith(expect.objectContaining({ connected: true }));
  });

  it('names the problem of a failed check', async () => {
    const { fixture, byTestId, type } = await render(DEFAULTS, 'PAPERLESS_AUTHENTICATION');
    type('paperless-base-url', 'https://paperless.example.org');
    type('paperless-token', 'wrong');
    fixture.detectChanges();
    byTestId('paperless-test')?.click();
    await fixture.whenStable();
    fixture.detectChanges();
    expect(byTestId('paperless-check-result')?.textContent).toContain('refused the API token');
  });

  it('keeps the stored token when changing and removes the connection after confirming', async () => {
    const { fixture, byTestId, api, ref } = await render({
      ...DEFAULTS,
      connected: true,
      baseUrl: 'https://paperless.example.org',
      version: 4,
    });
    expect((byTestId('paperless-save') as HTMLButtonElement).disabled).toBe(false);
    byTestId('paperless-save')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(savePaperlessConnection, {
      body: expect.not.objectContaining({ token: expect.anything() }),
    });
    expect(api.invoke).toHaveBeenCalledWith(savePaperlessConnection, {
      body: expect.objectContaining({ version: 4 }),
    });

    byTestId('paperless-delete')?.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(deletePaperlessConnection, { version: 4 });
    expect(ref.close).toHaveBeenCalledWith('deleted');
  });
});
