import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';

import { Api, acceptInvitation, lookupInvitation } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { InvitationPage, reloadApp } from './invitation-page';

describe('InvitationPage', () => {
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render(token: string | undefined, accept: () => Promise<unknown>) {
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === lookupInvitation
          ? Promise.resolve({ organizationName: 'Demo A', roles: ['READONLY', 'CLERK'] })
          : accept(),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [InvitationPage, translocoTesting()],
      providers: [{ provide: Api, useValue: api }],
    }).compileComponents();
    const fixture = TestBed.createComponent(InvitationPage);
    fixture.componentRef.setInput('token', token);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows organization and roles and joins, then loads the app again', async () => {
    const reload = vi.spyOn(reloadApp, 'to').mockImplementation(() => undefined);
    const { fixture, element, byTestId } = await render('abc', () => Promise.resolve({}));

    expect(api.invoke).toHaveBeenCalledWith(lookupInvitation, { body: { token: 'abc' } });
    expect(byTestId('invitation-organization')?.textContent).toContain('Demo A');
    expect(element.textContent).toMatch(/Clerk,\s*Read only/);

    byTestId('invitation-accept')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(acceptInvitation, { body: { token: 'abc' } });
    expect(reload).toHaveBeenCalledWith('/');
  });

  it('explains when the login already belongs to an organization', async () => {
    const { fixture, byTestId } = await render('abc', () =>
      Promise.reject(
        new HttpErrorResponse({ status: 409, error: { status: 409, code: 'ALREADY_MEMBER' } }),
      ),
    );

    byTestId('invitation-accept')!.click();
    await fixture.whenStable();

    expect(byTestId('invitation-error')?.textContent).toContain('already a member');
    expect(byTestId('invitation-accept')).toBeNull();
  });

  it('asks to log in with the invited address', async () => {
    const { fixture, byTestId } = await render('abc', () =>
      Promise.reject(
        new HttpErrorResponse({
          status: 409,
          error: { status: 409, code: 'INVITATION_OTHER_EMAIL' },
        }),
      ),
    );

    byTestId('invitation-accept')!.click();
    await fixture.whenStable();

    expect(byTestId('invitation-error')?.textContent).toContain('another email address');
  });

  it('reports a missing token as invalid', async () => {
    const { byTestId } = await render(undefined, () => Promise.resolve({}));

    expect(byTestId('invitation-invalid')).not.toBeNull();
    expect(api.invoke).not.toHaveBeenCalled();
  });
});
