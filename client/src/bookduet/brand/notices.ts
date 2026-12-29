import { REPOSITORY_URL, sourceUrl } from './brand'

/** What ADDITIONAL_TERMS.md asks to show, word for word: these stay in English and are never translated. */
export const POWERED_BY = 'Powered by BookOrbit'
export const ORIGINAL_PROJECT_URL = 'https://github.com/bookorbit/bookorbit'
export const MODIFIED = 'This is a modified version of BookOrbit and is not an official BookOrbit release. First modified 2026-12-23.'

export const LICENSE_URL = `${REPOSITORY_URL}/blob/main/LICENSE`
export const ADDITIONAL_TERMS_URL = `${REPOSITORY_URL}/blob/main/ADDITIONAL_TERMS.md`
/** For the person who makes BookOrbit. */
export const SUPPORT_URL = 'https://ko-fi.com/neonbookorbit'

/** The source of the version that this page was built from. The image's build sets the version. */
export function runningSourceUrl(): string {
  return sourceUrl(import.meta.env.VITE_APP_VERSION ?? '')
}
