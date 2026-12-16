import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterLink } from '@angular/router';

import { RowLink } from './row-link.directive';

@Component({ template: '' })
class Target {}

@Component({
  imports: [RowLink, RouterLink],
  template: `<table>
    <tr otRowLink>
      <td><a routerLink="/requests/7">R-7</a></td>
      <td class="plain">Other request</td>
      <td><button type="button" class="action" (click)="clicked = true">Act</button></td>
    </tr>
  </table>`,
})
class Host {
  clicked = false;
}

describe('RowLink (requirement 134)', () => {
  async function render() {
    TestBed.configureTestingModule({
      imports: [Host],
      providers: [provideRouter([{ path: 'requests/:id', component: Target }])],
    });
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    return {
      fixture,
      element: fixture.nativeElement as HTMLElement,
      router: TestBed.inject(Router),
    };
  }

  it('opens the record with a click anywhere in the row', async () => {
    const { fixture, element, router } = await render();
    (element.querySelector('.plain') as HTMLElement).click();
    await fixture.whenStable();
    expect(router.url).toBe('/requests/7');
  });

  it('leaves buttons of the row their own action', async () => {
    const { fixture, element, router } = await render();
    (element.querySelector('.action') as HTMLElement).click();
    await fixture.whenStable();
    expect(fixture.componentInstance.clicked).toBe(true);
    expect(router.url).toBe('/');
  });

  it('opens a new tab with Ctrl or Cmd', async () => {
    const { element } = await render();
    const open = vi.spyOn(window, 'open').mockReturnValue(null);
    element
      .querySelector('.plain')!
      .dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true }));
    expect(open).toHaveBeenCalledWith(expect.stringContaining('/requests/7'), '_blank', 'noopener');
    open.mockRestore();
  });
});
