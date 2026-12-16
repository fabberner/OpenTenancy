# Dependency licenses (requirement 050, decision 147)

`./gradlew checkLicenses` (part of `check`) fails when a library of the runtime classpath has no license of
`allowed-licenses.json`. A library with several licenses passes when one of them is allowed (dual licensing).

**Allowed:** permissive licenses (Apache 2.0, MIT, BSD, public domain), Eclipse Public License, GPL 2 with Classpath
Exception, and the weak copyleft licenses LGPL, MPL and CDDL – the libraries are used unmodified and linked
dynamically (decision 147).

**Forbidden:** GPL without linking exception, AGPL, SSPL, BUSL / Commons Clause and unknown licenses.

## Exceptions

| Library | License | Reason |
|---|---|---|

New exceptions need a reason here and a review by the owner.
