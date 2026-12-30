import { enableAutoUnmount, mount, RouterLinkStub } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { computed, h, nextTick, reactive, ref } from 'vue'
import { defaultSidebarLayout } from '@/composables/useSidebarPrefs'
import AppSidebar from '@/components/AppSidebar.vue'
import { SidebarProvider } from '@/components/ui/sidebar'
import { button, inEnglish } from '@/bookduet/__tests__/world'

const { state, reload } = vi.hoisted(() => ({ state: { dock: 0, takesRequests: false }, reload: vi.fn<() => void>() }))
const route = reactive({ name: 'dashboard', params: {}, query: {} })
const layout = reactive(defaultSidebarLayout())
const open = () => ({ open: true })
const sections = reactive({
  reading: open(),
  browse: open(),
  libraries: open(),
  smartScopes: open(),
  collections: open(),
  manage: { open: false },
})

vi.mock('vue-router', async (original) => ({
  ...(await original<object>()),
  useRoute: () => route,
  useRouter: () => ({ push: vi.fn<() => void>() }),
}))
vi.mock('@/features/auth/composables/usePermissions', () => ({
  usePermissions: () => ({ hasPermission: () => true, isDemoRestrictedAccount: ref(false) }),
}))
vi.mock('@/features/book-dock/composables/useBookDockSummary', () => ({
  useBookDockSummary: () => ({ summary: computed(() => ({ total: state.dock })) }),
}))
vi.mock('@/bookduet/ratings/useWebsiteChoice', () => ({
  useWebsiteChoice: () => ({ takesRequests: computed(() => state.takesRequests), ask: () => Promise.resolve(true), reload }),
}))
vi.mock('@/bookduet/drop/useDrops', () => ({ useDropQuestions: () => ref(0) }))
vi.mock('@/bookduet/made/useMadeBooks', () => ({ useHasMadeBooks: () => ref(true) }))
vi.mock('@/features/jobs/composables/useJobsSummary', () => ({ useJobsSummary: () => ({ summary: ref(null) }), followJobsSummary: () => () => {} }))
vi.mock('@/composables/useSidebarDataSync', () => ({ useSidebarDataSync: () => ({ outstandingRequestTotal: ref(0) }) }))
vi.mock('@/composables/useSidebarPrefs', async (original) => ({
  ...(await original<object>()),
  useSidebarPrefs: () => ({
    sections,
    layout,
    setSectionCap: () => {},
    readDeviceValue: (_: string, value: unknown) => value,
    writeDeviceValue: () => {},
    toggleSection: (id: keyof typeof sections) => (sections[id].open = !sections[id].open),
  }),
}))

enableAutoUnmount(afterEach)
beforeEach(async () => {
  Object.assign(state, { dock: 0, takesRequests: false })
  route.name = 'dashboard'
  reload.mockClear()
  Object.assign(layout, defaultSidebarLayout())
  for (const [id, section] of Object.entries(sections)) section.open = id !== 'manage'
  await inEnglish()
})

const sidebar = () =>
  mount(SidebarProvider, {
    slots: { default: () => h(AppSidebar) },
    global: {
      plugins: [createPinia()],
      stubs: {
        RouterLink: RouterLinkStub,
        SettingsSidebar: true,
        SidebarDock: true,
        SidebarFooterBar: true,
        SidebarEntitySection: { props: ['label'], template: '<p>{{ label }}</p>' },
      },
    },
  })
/** Everything in the sidebar from the top: the pages, and the headings of what can be folded. */
const rows = (page: ReturnType<typeof sidebar>) =>
  page
    .findAll('[data-sidebar=group] a, button[aria-expanded], [data-sidebar=content] p')
    .filter((one) => !one.element.closest('[inert]'))
    .map((one) => one.text())
    .filter(Boolean)

describe('The sidebar', () => {
  it('has Home and Discover on top, then the library, the reading, and Manage folded at the bottom', () => {
    expect(rows(sidebar())).toEqual([
      'Home',
      'Discover',
      'Libraries',
      'Authors',
      'Series',
      'Genres',
      'Reading',
      'My reading',
      'My taste',
      'Statistics',
      'History',
      'Achievements',
      'Annotations',
      'Smart Scopes',
      'Collections',
      'Manage',
      'Settings',
    ])
  })

  it('unfolds Manage, where Requests are only when books can be downloaded', async () => {
    const page = sidebar()
    const manage = () => rows(page).slice(rows(page).indexOf('Manage'))
    await button(page, 'Manage').trigger('click')
    expect(manage()).toEqual(['Manage', 'Library Dock', 'Drop folder', 'Made with a voice', 'Tools', 'Jobs', 'Settings'])
    page.unmount()
    state.takesRequests = true
    expect(rows(sidebar())).toContain('Requests (Beta)')
  })

  it('asks again whether books can be downloaded after the settings, where that is set up', async () => {
    sidebar()
    route.name = 'settings-downloads'
    await nextTick()
    expect(reload).not.toHaveBeenCalled()
    route.name = 'dashboard'
    await nextTick()
    expect(reload).toHaveBeenCalledOnce()
  })

  it('calls the way home what the page is called', () => {
    expect(sidebar().find('a[aria-label="Home"]').exists()).toBe(true)
  })

  it('has the settings below what scrolls', () => {
    const settings = button(sidebar(), 'Manage').element.closest('.overflow-y-auto')!
    expect(settings.textContent).not.toContain('Settings')
    expect(settings.parentElement!.textContent).toContain('Settings')
  })

  it('says on the folded Manage how much waits there', () => {
    state.dock = 3
    expect(rows(sidebar())).toContain('Manage3')
  })

  it('has Manage where the user puts it', () => {
    layout.groupOrder = ['manage', 'libraries']
    expect(rows(sidebar()).slice(0, 5)).toEqual(['Home', 'Discover', 'Manage', 'Libraries', 'Authors'])
    expect(rows(sidebar()).at(-1)).toBe('Settings')
    layout.hidden = ['manage']
    expect(rows(sidebar())).not.toContain('Manage')
  })

  it('folds what is in the libraries with them, but only right below them', () => {
    sections.libraries.open = false
    expect(rows(sidebar())).not.toContain('Authors')
    layout.groupOrder = ['browse', 'libraries']
    expect(rows(sidebar())).toEqual(expect.arrayContaining(['Browse', 'Authors', 'Libraries']))
  })
})
