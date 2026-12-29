import type { Component } from "svelte";
import Home from "./pages/Home.svelte";
import Library from "./pages/Library.svelte";

/** Les pages redessinées, par route. Une route absente s'affiche dans son ancienne version, aux nouvelles couleurs. */
export const PAGES: Record<string, Component> = {
  "/": Home,
  "/library": Library,
};
