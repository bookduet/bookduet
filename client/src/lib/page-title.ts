import { APP_NAME } from '@/bookduet/brand/brand'

export const APP_TITLE = APP_NAME

export function formatPageTitle(leaf: string | null | undefined): string {
  const trimmed = (leaf ?? '').trim()
  if (!trimmed) return APP_TITLE
  return `${trimmed} · ${APP_TITLE}`
}
