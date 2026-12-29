<script setup lang="ts">
import picture from './sign-in.webp'

defineProps<{
  /** Beside the form; above it otherwise. */
  split: boolean
}>()
</script>

<template>
  <img
    :src="picture"
    alt=""
    class="pointer-events-none absolute object-cover"
    :class="split ? 'sign-in-side inset-y-4 end-4 h-[calc(100%-2rem)] rounded-3xl' : 'sign-in-band inset-x-0 top-0 h-(--auth-sky-height) w-full'"
  />
</template>

<style scoped>
/* What the form and its margins leave, and never more than half. */
.sign-in-side {
  width: min(50%, calc(100% - clamp(3rem, 11vw, 24rem) - 29rem));
}

/* Above the form, the picture ends before it reaches the name. */
.sign-in-band {
  mask-image: linear-gradient(#000 calc(100% - 7rem), transparent calc(100% - 0.5rem));
}
</style>
