/// <reference types="vite/client" />

import 'vue-router'
import type { Permission } from '@bookorbit/types'
import type { RouteLocationNormalizedLoaded } from 'vue-router'

declare global {
  interface ImportMetaEnv {
    /** The version this website is built as, for the link to its source. */
    readonly VITE_APP_VERSION?: string
  }
}

declare module 'vue-router' {
  interface RouteMeta {
    public?: boolean
    /** A list is any of them: one is enough. */
    requiredPermission?: Permission | readonly Permission[]
    forbiddenPermission?: Permission
    permissionFallback?: string
    maxWidth?: string
    title?: string | ((to: RouteLocationNormalizedLoaded) => string)
    /** The view opens with a PageTitleRow, which carries the phone menu and search buttons itself. */
    titleRow?: boolean
  }
}
