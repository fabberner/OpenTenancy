import { dropContext } from './file-drop.service';

describe('dropContext', () => {
  it('takes the record of the page from its address', () => {
    expect(dropContext('/properties/7?tab=documents')).toEqual({ propertyId: 7 });
    expect(dropContext('/units/3')).toEqual({ unitId: 3 });
    expect(dropContext('/leases/12/edit')).toEqual({ leaseId: 12 });
    expect(dropContext('/contacts/5')).toEqual({ contactId: 5 });
    expect(dropContext('/tasks')).toEqual({});
  });
});
