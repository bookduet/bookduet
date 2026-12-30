import { i18n } from '@/i18n'
import { formatDate, formatNumber } from '@/i18n/formatters'

/** "6 h", or "20 min" when it is less than one. */
export function timeOf(minutes: number): string {
  const { t } = i18n.global
  if (minutes < 60) return t('bookduet.reading.minutes', { count: formatNumber(Math.round(minutes)) })
  return t('bookduet.reading.hours', { count: formatNumber(Math.round(minutes / 60)) })
}

/** "5 h 40", or "20 min" when it is less than an hour. */
export function longTimeOf(minutes: number): string {
  const all = Math.round(minutes)
  if (all < 60 || all % 60 === 0) return timeOf(all)
  return i18n.global.t('bookduet.home.time', { hours: formatNumber(Math.floor(all / 60)), minutes: String(all % 60).padStart(2, '0') })
}

/** The noon of a day such as "2026-12-18", which is in that day wherever the reader is. */
export const noonOf = (day: string) => new Date(`${day}T12:00:00`)

/** "18 December", with the year when it is another one. */
export function dayName(day: string): string {
  const at = noonOf(day)
  const year = at.getFullYear() === new Date().getFullYear() ? {} : ({ year: 'numeric' } as const)
  return formatDate(at, { day: 'numeric', month: 'long', ...year })
}

/** Where the reader is, as their days are counted there. */
export const zoneHere = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
