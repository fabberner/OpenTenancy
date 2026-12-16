import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { translocoTesting } from '../../../testing/transloco-testing';
import { ticketMoveAllowed } from '../../pages/tickets/ticket-board';
import { initials } from '../../pages/tasks/task-board';
import { BoardColumn, BoardMove, KanbanBoard } from './kanban-board';
import { isDisabled } from '../../../testing/disabled';

interface Card {
  readonly id: number;
  readonly title: string;
}

@Component({
  imports: [KanbanBoard],
  template: `
    <ot-kanban-board
      [columns]="columns()"
      [idOf]="idOf"
      [allowed]="allowed"
      [canMove]="canMove()"
      (moved)="moves.push($event)"
    >
      <ng-template let-card>{{ card.title }}</ng-template>
    </ot-kanban-board>
  `,
})
class Host {
  readonly columns = signal<readonly BoardColumn<Card>[]>([
    { key: 'OPEN', label: 'Open', items: [{ id: 1, title: 'Rückruf' }], total: 1 },
    { key: 'WAITING', label: 'Waiting', items: [], total: 0 },
    { key: 'DONE', label: 'Done', items: [{ id: 2, title: 'Alt' }], total: 140 },
  ]);
  readonly canMove = signal(true);
  readonly idOf = (card: Card) => card.id;
  readonly allowed = (_: Card, from: string, to: string) => !(from === 'DONE' && to === 'WAITING');
  readonly moves: BoardMove<Card>[] = [];
}

describe('KanbanBoard', () => {
  async function render() {
    await TestBed.configureTestingModule({
      imports: [Host, translocoTesting()],
    }).compileComponents();
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, element, byTestId };
  }

  it('shows the columns with their cards, counts and the number of further cards', async () => {
    const { byTestId } = await render();

    expect(byTestId('board-OPEN')!.textContent).toContain('Rückruf');
    expect(byTestId('board-count-DONE')!.textContent?.trim()).toBe('140');
    expect(byTestId('board-DONE')!.textContent).toContain('139 more in the list');
    expect(byTestId('board-WAITING')!.textContent).toContain('Nothing here');
  });

  it('moves a card with the menu and disables columns that are not allowed', async () => {
    const { fixture, byTestId } = await render();

    byTestId('board-move-1')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="board-move-1-WAITING"]')!.click();
    expect(fixture.componentInstance.moves).toEqual([
      { item: { id: 1, title: 'Rückruf' }, from: 'OPEN', to: 'WAITING' },
    ]);

    byTestId('board-move-2')!.click();
    await fixture.whenStable();
    expect(isDisabled(document.querySelector('[data-testid="board-move-2-WAITING"]'))).toBe(true);
  });

  it('offers no moving without permission', async () => {
    const { fixture, byTestId } = await render();
    fixture.componentInstance.canMove.set(false);
    await fixture.whenStable();

    expect(byTestId('board-move-1')).toBeNull();
  });

  it('allows the ticket transitions of the backend only', () => {
    expect(ticketMoveAllowed('NEW', 'WAITING')).toBe(true);
    expect(ticketMoveAllowed('WAITING', 'NEW')).toBe(false);
    expect(ticketMoveAllowed('DONE', 'IN_PROGRESS')).toBe(true);
    expect(ticketMoveAllowed('DONE', 'WAITING')).toBe(false);
  });

  it('shortens names to initials', () => {
    expect(initials('Mia Manager')).toBe('MM');
    expect(initials('Schulz, Jonas')).toBe('SJ');
    expect(initials(undefined)).toBe('');
  });
});
