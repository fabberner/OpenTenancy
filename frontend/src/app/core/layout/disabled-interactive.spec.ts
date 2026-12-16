import { guardDisabledInteractive } from './disabled-interactive';

describe('guardDisabledInteractive (requirement 221)', () => {
  let remove: () => void;
  let host: HTMLElement;

  beforeEach(() => {
    remove = guardDisabledInteractive(document);
    host = document.createElement('div');
    document.body.appendChild(host);
  });

  afterEach(() => {
    remove();
    host.remove();
  });

  it('stops the click on a button that is disabled but keeps its tooltip', () => {
    host.innerHTML = '<button aria-disabled="true"><span>Send</span></button>';
    const clicked = vi.fn();
    host.querySelector('button')!.addEventListener('click', clicked);

    host.querySelector('span')!.click();
    host.querySelector('button')!.click();

    expect(clicked).not.toHaveBeenCalled();
  });

  it('lets clicks on enabled buttons through', () => {
    host.innerHTML = '<button aria-disabled="false">Send</button>';
    const clicked = vi.fn();
    host.querySelector('button')!.addEventListener('click', clicked);

    host.querySelector('button')!.click();

    expect(clicked).toHaveBeenCalledTimes(1);
  });
});
