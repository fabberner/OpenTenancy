import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

import { TestBed } from '@angular/core/testing';

import { Flag, LANGUAGE_COUNTRIES, flagUrl } from './flag';
import { AVAILABLE_LANGUAGES } from './languages';

/** The country codes of the backend (Java's Locale.getISOCountries(), SelectionList.COUNTRY_CODES). */
const ISO_COUNTRIES =
  'AD,AE,AF,AG,AI,AL,AM,AO,AQ,AR,AS,AT,AU,AW,AX,AZ,BA,BB,BD,BE,BF,BG,BH,BI,BJ,BL,BM,BN,BO,BQ,BR,BS,BT,BV,BW,BY,BZ,CA,CC,CD,CF,CG,CH,CI,CK,CL,CM,CN,CO,CR,CU,CV,CW,CX,CY,CZ,DE,DJ,DK,DM,DO,DZ,EC,EE,EG,EH,ER,ES,ET,FI,FJ,FK,FM,FO,FR,GA,GB,GD,GE,GF,GG,GH,GI,GL,GM,GN,GP,GQ,GR,GS,GT,GU,GW,GY,HK,HM,HN,HR,HT,HU,ID,IE,IL,IM,IN,IO,IQ,IR,IS,IT,JE,JM,JO,JP,KE,KG,KH,KI,KM,KN,KP,KR,KW,KY,KZ,LA,LB,LC,LI,LK,LR,LS,LT,LU,LV,LY,MA,MC,MD,ME,MF,MG,MH,MK,ML,MM,MN,MO,MP,MQ,MR,MS,MT,MU,MV,MW,MX,MY,MZ,NA,NC,NE,NF,NG,NI,NL,NO,NP,NR,NU,NZ,OM,PA,PE,PF,PG,PH,PK,PL,PM,PN,PR,PS,PT,PW,PY,QA,RE,RO,RS,RU,RW,SA,SB,SC,SD,SE,SG,SH,SI,SJ,SK,SL,SM,SN,SO,SR,SS,ST,SV,SX,SY,SZ,TC,TD,TF,TG,TH,TJ,TK,TL,TM,TN,TO,TR,TT,TV,TW,TZ,UA,UG,UM,US,UY,UZ,VA,VC,VE,VG,VI,VN,VU,WF,WS,YE,YT,ZA,ZM,ZW'.split(
    ',',
  );
const FLAGS = 'node_modules/flag-icons/flags/4x3';

describe('Flag (requirement 114)', () => {
  it('has a bundled flag for every country code and every language', () => {
    const codes = [...ISO_COUNTRIES, ...AVAILABLE_LANGUAGES.map((l) => LANGUAGE_COUNTRIES[l])];
    const missing = codes.filter((code) => !existsSync(join(FLAGS, `${code.toLowerCase()}.svg`)));
    expect(missing).toEqual([]);
  });

  it('copies the flags into the build, so no flag is loaded from elsewhere', () => {
    const angular = readFileSync('angular.json', 'utf8');
    expect(angular).toContain('"input": "node_modules/flag-icons/flags/4x3"');
    expect(angular).toContain('"output": "flags"');
  });

  it('accepts only two-letter codes', () => {
    expect(flagUrl('TR')).toBe('flags/tr.svg');
    expect(flagUrl('')).toBeNull();
    expect(flagUrl('../x')).toBeNull();
    expect(flagUrl(null)).toBeNull();
  });

  it('shows a language by its country and leaves the space empty without a code', async () => {
    const fixture = TestBed.createComponent(Flag);
    fixture.componentRef.setInput('language', 'en');
    await fixture.whenStable();
    const img = (fixture.nativeElement as HTMLElement).querySelector('img');
    expect(img?.getAttribute('src')).toBe('flags/gb.svg');
    expect(img?.getAttribute('alt')).toBe('');

    fixture.componentRef.setInput('language', undefined);
    fixture.componentRef.setInput('country', 'XX1');
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('img')).toBeNull();
  });
});
