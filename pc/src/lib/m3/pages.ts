import type { Component } from "svelte";
import Artist from "./pages/Artist.svelte";
import Collection from "./pages/Collection.svelte";
import Files from "./pages/Files.svelte";
import Home from "./pages/Home.svelte";
import Library from "./pages/Library.svelte";
import Playlist from "./pages/Playlist.svelte";
import Search from "./pages/Search.svelte";
import Section from "./pages/Section.svelte";

/** Les pages redessinées, par route. Une route absente s'affiche dans son ancienne version, aux nouvelles couleurs. */
export const PAGES: Record<string, Component> = {
  "/": Home,
  "/search": Search,
  "/library": Library,
  "/library/files": Files,
  "/library/[tab]": Section,
  "/collection/[id]": Collection,
  "/playlist/[pid]": Playlist,
  "/artist/[id]": Artist,
};
