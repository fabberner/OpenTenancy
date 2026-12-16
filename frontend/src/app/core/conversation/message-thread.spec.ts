import { TestBed } from '@angular/core/testing';

import { Api } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { MessageThread, ThreadMessage } from './message-thread';

const messages: ThreadMessage[] = [
  {
    id: 1,
    text: 'Wie groß ist das Paket?',
    fromRequester: false,
    authorName: 'Mia Manager',
    createdAt: '2026-12-01T19:55:00Z',
    question: true,
  },
  {
    id: 2,
    text: 'Etwa 2 m.',
    fromRequester: true,
    authorName: 'Schulz, Jonas',
    createdAt: '2026-12-01T19:56:00Z',
  },
];

describe('MessageThread (requirement 135)', () => {
  async function render(perspective: 'staff' | 'portal') {
    TestBed.configureTestingModule({
      imports: [MessageThread, translocoTesting()],
      providers: [{ provide: Api, useValue: { invoke: vi.fn().mockResolvedValue(null) } }],
    });
    const fixture = TestBed.createComponent(MessageThread);
    fixture.componentRef.setInput('messages', messages);
    fixture.componentRef.setInput('perspective', perspective);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows the management on the own side for staff, with names', async () => {
    const element = await render('staff');
    const [first, second] = Array.from(element.querySelectorAll('li'));
    expect(first.classList).toContain('own');
    expect(first.textContent).toContain('Mia Manager');
    expect(second.classList).not.toContain('own');
  });

  it('shows the requester on the own side in the portal, the management without names', async () => {
    const element = await render('portal');
    const [first, second] = Array.from(element.querySelectorAll('li'));
    expect(first.classList).not.toContain('own');
    expect(first.textContent).not.toContain('Mia Manager');
    expect(second.classList).toContain('own');
  });
});
