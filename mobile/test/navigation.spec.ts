import { describe, expect, it } from 'vitest';

import { classify } from '../src/navigation';

const installations = [
  { id: '1', url: 'https://nas.local:8443', name: 'NAS' },
  {
    id: '2',
    url: 'https://verwaltung.example.com',
    name: 'Büro',
    authority: 'https://login.example.com',
  },
];

/** The same cases as NavigationRulesTest.java (Android) and desktop/test/navigation.spec.ts. */
describe('navigation rules (requirement 120)', () => {
  it.each([
    ['https://nas.local:8443/tasks', 'app'],
    ['https://verwaltung.example.com/portal', 'app'],
    ['https://login.example.com/realms/x/protocol/openid-connect/auth', 'app'],
    ['https://nas.local:9443/', 'external'],
    ['http://nas.local:8443/', 'external'],
    ['https://www.example.org/', 'external'],
    ['mailto:info@example.com', 'external'],
    ['tel:+49301234', 'external'],
    ['geo:0,0?q=Lindenstra%C3%9Fe%201%2C%2010115%20Berlin', 'external'],
    ['blob:https://nas.local:8443/1b2c', 'app'],
    ['blob:https://evil.example/1b2c', 'blocked'],
    ['file:///etc/passwd', 'blocked'],
    ['javascript:alert(1)', 'blocked'],
    ['not a url', 'blocked'],
  ])('%s → %s', (url, target) => {
    expect(classify(url, installations)).toBe(target);
  });
});
