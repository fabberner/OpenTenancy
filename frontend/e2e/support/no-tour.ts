/**
 * Browser storage in which the interactive tour is switched off (requirement 052): set for all E2E tests and help
 * screenshots, so the offer after a first login does not cover the page. The tour test uses `englishState`.
 *
 * The browser also has English as its last language: the demo organizations are German, and demo users without a
 * language of their own follow the last language of the browser before the organization's (requirement 087).
 */
export function noTourState(baseURL: string) {
  return {
    cookies: [],
    origins: [
      {
        origin: baseURL,
        localStorage: [
          { name: 'ot.tour', value: 'off' },
          { name: 'ot.language', value: 'en' },
        ],
      },
    ],
  };
}

/** Browser storage with English as the last language only (the tour is offered). */
export function englishState(baseURL: string) {
  return {
    cookies: [],
    origins: [{ origin: baseURL, localStorage: [{ name: 'ot.language', value: 'en' }] }],
  };
}
