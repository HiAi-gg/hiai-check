import { mount } from 'svelte';
import Check from './src/Check.svelte';
const target = document.querySelector('main')!;
target.replaceChildren();
mount(Check, { target });
