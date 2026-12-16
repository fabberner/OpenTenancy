import { TestBed } from '@angular/core/testing';

import { Api, listUsers } from '../../api';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ME, UNASSIGNED, UserOptions, assigneeFilter } from './user-options';

describe('UserOptions (requirement 221)', () => {
  async function options() {
    TestBed.configureTestingModule({
      imports: [translocoTesting()],
      providers: [
        {
          provide: Api,
          useValue: {
            invoke: vi.fn((fn: unknown) =>
              Promise.resolve(
                fn === listUsers
                  ? [
                      { id: 3, displayName: 'Zoe Zimmer', active: true },
                      { id: 4, displayName: 'Old Clerk', active: false },
                      { id: 5, displayName: 'Anna Admin', active: true },
                      { id: 6, active: true },
                    ]
                  : [],
              ),
            ),
          },
        },
      ],
    });
    const users = TestBed.inject(UserOptions);
    await vi.waitFor(() => expect(users.options().length).toBe(4));
    return users;
  }

  it('sorts users by name and puts deactivated users last', async () => {
    const users = await options();
    expect(users.options()).toEqual([
      { value: '5', label: 'Anna Admin' },
      { value: '6', label: expect.stringContaining('6') as string },
      { value: '3', label: 'Zoe Zimmer' },
      { value: '4', label: 'Old Clerk (deactivated)' },
    ]);
  });

  it('offers "Me" first and, if asked, "Unassigned" second', async () => {
    const users = await options();
    expect(users.assigneeOptions(true)().slice(0, 3)).toEqual([
      { value: ME, label: 'Me' },
      { value: UNASSIGNED, label: 'Unassigned' },
      { value: '5', label: 'Anna Admin' },
    ]);
    expect(
      users
        .assigneeOptions(false)()
        .map((o) => o.value),
    ).toEqual([ME, '5', '6', '3', '4']);
  });

  it('turns a chip value into API parameters', () => {
    const me = vi.fn(() => 9);
    expect(assigneeFilter(undefined, me)).toEqual({});
    expect(assigneeFilter('12', me)).toEqual({ assigneeId: 12 });
    expect(assigneeFilter(UNASSIGNED, me)).toEqual({ unassigned: true });
    expect(me).not.toHaveBeenCalled();
    expect(assigneeFilter(ME, me)).toEqual({ assigneeId: 9 });
    expect(assigneeFilter(ME, () => null)).toEqual({});
  });
});
