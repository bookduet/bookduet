import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

/** What a list is asked for is in the address, so that a link, a reload and the way back show the same. */
export function useWish<K extends string>(usual: Record<K, string>) {
  const route = useRoute()
  const router = useRouter()
  const wish = computed(() => {
    const said = (name: K) => (typeof route.query[name] === 'string' ? (route.query[name] as string) : usual[name])
    return Object.fromEntries((Object.keys(usual) as K[]).map((name) => [name, said(name)])) as Record<K, string>
  })

  function choose(name: K, value: string | number) {
    const isUsual = String(value) === usual[name]
    void router.replace({ query: { ...route.query, [name]: isUsual ? undefined : String(value) } })
  }
  return { wish, choose }
}
