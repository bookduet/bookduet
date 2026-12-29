<script setup lang="ts">
import { useMediaQuery } from '@vueuse/core'
import BrandWordmark from '@/bookduet/brand/BrandWordmark.vue'
import SignInPicture from '@/bookduet/brand/SignInPicture.vue'
import { APP_NAME } from '@/bookduet/brand/brand'
import PublicLegalNotices from '@/components/legal/PublicLegalNotices.vue'
import AuthAppearanceToolbar from './AuthAppearanceToolbar.vue'

withDefaults(defineProps<{ heading: string; description?: string; wide?: boolean }>(), { description: undefined, wide: false })

// The picture sits beside the form when the window is wider than tall, and above it otherwise.
const split = useMediaQuery('(min-width: 64rem) and (min-aspect-ratio: 1/1)')
</script>

<template>
  <div
    class="auth-sky relative isolate flex min-h-svh flex-col overflow-x-clip bg-(--auth-sky)"
    :class="split ? 'px-[clamp(3rem,11vw,24rem)] pt-20 pb-7' : ['items-center px-6 pt-(--auth-sky-height) pb-6', { 'is-tall': wide }]"
  >
    <SignInPicture :split="split" class="-z-10" />
    <AuthAppearanceToolbar />

    <section
      class="relative w-full"
      :class="[split ? 'my-auto' : 'mb-auto', wide ? 'max-w-[26rem]' : 'max-w-[22.5rem]']"
      aria-labelledby="auth-heading"
    >
      <p class="text-foreground" :class="split ? 'mb-10' : 'mb-7'">
        <span class="sr-only">{{ APP_NAME }}</span>
        <BrandWordmark :height="split ? 34 : 30" />
      </p>
      <header :class="split ? 'mb-6' : 'mb-5'">
        <h1
          id="auth-heading"
          class="font-serif font-semibold tracking-[-0.01em] text-foreground"
          :class="split ? 'text-[1.625rem]/8' : 'text-[1.375rem]/7'"
        >
          {{ heading }}
        </h1>
        <p v-if="description" class="mt-1 text-sm text-muted-foreground">{{ description }}</p>
      </header>

      <slot />
    </section>

    <div class="relative mt-10 flex"><PublicLegalNotices /></div>
  </div>
</template>

<style scoped>
.auth-sky {
  --auth-sky-height: clamp(10rem, 38svh, 26rem);
}

/* A long form starts higher, so its first field is still on the first screen. */
.auth-sky.is-tall {
  --auth-sky-height: clamp(9rem, 27svh, 18rem);
}
</style>
