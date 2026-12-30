import type { Component } from "svelte";
import Blind from "./pages/Blind.svelte";
import Artist from "./pages/Artist.svelte";
import Collection from "./pages/Collection.svelte";
import Files from "./pages/Files.svelte";
import History from "./pages/History.svelte";
import Home from "./pages/Home.svelte";
import Library from "./pages/Library.svelte";
import Playlist from "./pages/Playlist.svelte";
import Quiz from "./pages/Quiz.svelte";
import Search from "./pages/Search.svelte";
import Section from "./pages/Section.svelte";
import Settings from "./pages/Settings.svelte";
import Smart from "./pages/Smart.svelte";
import Together from "./pages/Together.svelte";
import Wrapped from "./pages/Wrapped.svelte";

/** Les pages redessinées, par route. Une route absente garde son ancienne version : l'histoire du Wrapped, qui a ses propres couleurs. */
export const PAGES: Record<string, Component> = {
  "/": Home,
  "/search": Search,
  "/library": Library,
  "/library/files": Files,
  "/library/history": History,
  "/library/smart/[kind]": Smart,
  "/library/[tab]": Section,
  "/collection/[id]": Collection,
  "/playlist/[pid]": Playlist,
  "/artist/[id]": Artist,
  "/together": Together,
  "/blind": Blind,
  "/wrapped": Wrapped,
  "/wrapped/quiz": Quiz,
  "/settings": Settings,
};
