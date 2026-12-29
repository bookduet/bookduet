export const APP_NAME = 'BookDuet'
export const REPOSITORY_URL = 'https://github.com/bookduet/bookduet'
export const GUIDE_URL = `${REPOSITORY_URL}/blob/main/docs/bookduet/GUIDE.md`
/** The Android app: the newest version of it, to install or to give to Obtainium. */
export const ANDROID_APP_URL = `${REPOSITORY_URL}/releases/latest`

/** Texts about BookOrbit itself: who made it, its apps, its file format, and its plugin, which says so on the device. */
const ABOUT_BOOKORBIT = new Set([
  'components.legalNotices.originalDevelopment',
  'components.legalNotices.contributors',
  'components.sidebar.support',
  'components.sidebar.supportAria',
  'settings.admin.ai.mobileAppsSubtitle',
  'settings.reader.koreader.fileNaming.accountDescription',
  'settings.reader.koreader.latestPluginNote',
  'settings.reader.koreader.noDevicesSyncedHint',
  'settings.reader.koreader.notConfiguredHint',
  'settings.reader.koreader.pluginGuideTitle',
  'settings.reader.koreader.preconfiguredPlugin',
  'settings.reader.koreader.setupStepsHint',
  'settings.reader.koreader.syncUrlHint',
  'book.detail.storyGuide',
  'storyGuideImports',
])

/** Our name first, and then that of the plugin, in every language. */
const OURS_THEN_PLUGIN = 'settings.reader.koreader.renameDevice.description'

type MessageTree = { [key: string]: string | MessageTree }

/**
 * The same texts with our name for the app. BookOrbit's translations stay as they are in their files, so that its
 * updates to them merge.
 */
export function withOurName<T extends MessageTree>(messages: T, path = ''): T {
  const named = Object.entries(messages).map(([key, value]) => {
    const at = `${path}${key}`
    if (ABOUT_BOOKORBIT.has(at)) return [key, value]
    if (typeof value !== 'string') return [key, withOurName(value, `${at}.`)]
    return [key, value.replace(at === OURS_THEN_PLUGIN ? /Book[Oo]rbit/ : /Book[Oo]rbit/g, APP_NAME)]
  })
  return Object.fromEntries(named) as T
}

/** Where the source of this very version is, as the licence asks. */
export function sourceUrl(version: string): string {
  const [, tag, commit] = /^(?:(v\d+\.\d+\.\d+)|(?:sha-)?([0-9a-f]{7,40}))$/i.exec(version.trim()) ?? []
  return tag || commit ? `${REPOSITORY_URL}/tree/${tag ?? commit}` : REPOSITORY_URL
}
