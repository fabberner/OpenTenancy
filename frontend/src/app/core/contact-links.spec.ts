import { mapLink, telLink } from './contact-links';

const IPHONE = 'Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) AppleWebKit/605.1.15';
const ANDROID = 'Mozilla/5.0 (Linux; Android 16; Pixel 9) AppleWebKit/537.36 Chrome/140.0 Mobile';
const DESK = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/140.0';

describe('contact links (requirement 118)', () => {
  it('calls the number without spaces', () => {
    expect(telLink('+49 30 4445566')).toBe('tel:+49304445566');
    expect(telLink('+49 (0)151 123-45')).toBe('tel:+49015112345');
  });

  it('opens the map app of the phone and nothing at the desk', () => {
    const address = 'Ahornweg 5\n10115 Berlin';
    expect(mapLink(address, { userAgent: IPHONE, maxTouchPoints: 5 })).toBe(
      'https://maps.apple.com/?q=Ahornweg%205%2C%2010115%20Berlin',
    );
    expect(mapLink(address, { userAgent: ANDROID, maxTouchPoints: 5 })).toBe(
      'geo:0,0?q=Ahornweg%205%2C%2010115%20Berlin',
    );
    expect(mapLink(address, { userAgent: DESK, maxTouchPoints: 0 })).toBeNull();
    expect(mapLink(' ', { userAgent: ANDROID, maxTouchPoints: 5 })).toBeNull();
  });

  it('joins the lines of an address with commas and leaves out blank lines', () => {
    const phone = { userAgent: ANDROID, maxTouchPoints: 5 };
    expect(mapLink('\nAhornweg 5 \r\n \n  10115 Berlin\n', phone)).toBe(
      'geo:0,0?q=Ahornweg%205%2C%2010115%20Berlin',
    );
    expect(mapLink(' \n ', phone)).toBeNull();
  });
});
