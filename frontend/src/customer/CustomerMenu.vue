<script setup lang="ts">
import { imageUrl, type CustomerCategory, type CustomerMenuItem } from './cart'

defineProps<{ categories: CustomerCategory[]; canOrder: boolean }>()
const emit = defineEmits<{ choose: [item: CustomerMenuItem] }>()

function jump(id: number) {
  document.getElementById(`category-${id}`)?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}
</script>

<template>
  <nav v-if="categories.length > 1" class="categories" aria-label="分類">
    <button v-for="category in categories" :key="category.id" type="button" @click="jump(category.id)">
      {{ category.name }}
    </button>
  </nav>

  <section v-for="category in categories" :id="`category-${category.id}`" :key="category.id" class="category">
    <h2>{{ category.name }}</h2>
    <ul class="items">
      <li v-for="item in category.items" :key="item.id">
        <button type="button" class="item" :disabled="!canOrder" @click="emit('choose', item)">
          <img v-if="item.imageKey" :src="imageUrl(item.imageKey)" alt="" loading="lazy" />
          <span class="name">{{ item.name }}</span>
          <span class="price">${{ item.price }}</span>
        </button>
      </li>
    </ul>
  </section>
</template>

<style scoped>
.categories {
  position: sticky;
  top: 0;
  z-index: 1;
  display: flex;
  gap: 0.5rem;
  overflow-x: auto;
  padding: 0.5rem 0;
  background: #fff;
}
.categories button {
  flex: none;
}
.category {
  scroll-margin-top: 4rem;
}
h2 {
  margin: 1rem 0 0.5rem;
  font-size: 1.2rem;
}
.items {
  display: grid;
  gap: 0.5rem;
  margin: 0;
  padding: 0;
  list-style: none;
}
.item {
  display: flex;
  gap: 0.75rem;
  align-items: center;
  width: 100%;
  min-height: 4rem;
  text-align: left;
  background: #fff;
  border: 1px solid #ccc;
  border-radius: 0.5rem;
}
.item img {
  width: 4rem;
  height: 4rem;
  object-fit: cover;
  border-radius: 0.25rem;
}
.name {
  flex: 1;
}
.price {
  font-weight: bold;
}
</style>
