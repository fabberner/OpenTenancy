import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';

import { Api } from '../../api/api';
import { getContact } from '../../api/fn/contacts/get-contact';
import { listContacts } from '../../api/fn/contacts/list-contacts';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ContactChip } from './contact-chip';
import { signalFilter } from './list-toolbar';

@Component({
  imports: [ContactChip],
  template: `<ot-contact-chip [list]="filters" label="Contact" testId="contact" />`,
})
class Host {
  readonly contact = signal<string | null>(null);
  readonly filters = signalFilter({ contactId: this.contact });
}

describe('ContactChip (requirement 218)', () => {
  async function render(contact: string | null = null) {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listContacts
          ? Promise.resolve({ items: [{ id: 4, displayName: 'Schulz, Jonas' }], totalItems: 1 })
          : fn === getContact
            ? Promise.resolve({ id: 9, displayName: 'Berg, Mia' })
            : Promise.reject(new Error('unexpected call')),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [Host, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.contact.set(contact);
    await fixture.whenStable();
    const byTestId = (id: string) => document.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId, api };
  }

  it('searches a contact in its menu and filters by its ID', async () => {
    const { fixture, byTestId } = await render();
    expect(byTestId('contact-remove')).toBeNull();

    byTestId('contact')!.click();
    await fixture.whenStable();
    const search = byTestId('contact-search') as HTMLInputElement;
    search.value = 'Schulz';
    search.dispatchEvent(new Event('input'));
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(byTestId('contact-4')).not.toBeNull();
    });
    byTestId('contact-4')!.click();
    await fixture.whenStable();

    expect(fixture.componentInstance.contact()).toBe('4');
    expect(byTestId('contact')!.textContent).toContain('Contact: Schulz, Jonas');
    byTestId('contact-remove')!.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.contact()).toBeNull();
  });

  it('loads the name of a contact restored from the URL', async () => {
    const { fixture, byTestId, api } = await render('9');
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(getContact, { id: 9 });
    expect(byTestId('contact')!.textContent).toContain('Contact: Berg, Mia');
  });
});
