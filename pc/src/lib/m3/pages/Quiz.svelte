<script lang="ts">
  import { onMount } from "svelte";
  import { page } from "$app/state";
  import { build, verdict, type Question } from "$lib/wrapped/quiz";
  import { decode } from "$lib/wrapped/share";
  import Answers from "../Answers.svelte";
  import Empty from "../Empty.svelte";
  import Loading from "../Loading.svelte";
  import Shape from "../Shape.svelte";

  let questions = $state.raw<Question[]>([]);
  let who = $state("");
  let broken = $state(false);
  let at = $state(0);
  let chosen = $state<number | null>(null);
  let score = $state(0);
  const q = $derived(questions[at]);

  onMount(async () => {
    const card = await decode(page.url.searchParams.get("d") ?? "");
    if (!card) { broken = true; return; }
    who = card.name;
    questions = build(card);
  });

  function answer(i: number) {
    chosen = i;
    if (i === q.answer) score++;
  }
</script>

{#if broken}<Empty icon="link" title="Ce lien de quiz est illisible"><a class="m3-btn main" href="/wrapped">Retour</a></Empty>
{:else if !questions.length}<Loading />
{:else}
  <div class="quiz">
    {#if q}
      <p>Quiz de {who} · question {at + 1} / {questions.length}</p>
      <h1>{q.text}</h1>
      <Answers choices={q.options} {chosen} correct={chosen === null ? undefined : q.answer} disabled={chosen !== null} onpick={answer} />
      {#if chosen !== null}<p class="say" role="status"><b>{chosen === q.answer ? "Bien vu !" : "Raté."}</b> {q.detail}</p>
        <button class="m3-btn main huge" onclick={() => { at++; chosen = null; }}>{at + 1 < questions.length ? "Question suivante" : "Voir le score"}</button>{/if}
    {:else}
      <p>Quiz de {who}</p>
      <Shape shape="verySunny" size="300px" color="var(--md-primary)"><strong>{score}/{questions.length}</strong></Shape>
      <h2>{verdict(score, questions.length)}</h2>
      <div><button class="m3-btn main huge" onclick={() => { at = 0; chosen = null; score = 0; }}>Rejouer</button> <a class="m3-btn huge" href="/wrapped">Terminer</a></div>
    {/if}
  </div>
{/if}

<style>
  .quiz { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 24px; max-width: 860px; margin: 0 auto; padding-top: 30px; } p { font-weight: 600; color: var(--md-on-surface-variant); } .say { font-size: 18px; color: var(--md-on-surface); }
  h1 { font-size: clamp(34px, 6cqw, 56px); text-wrap: balance; margin-bottom: 10px; } strong { color: var(--md-on-primary); font: 800 84px/1 var(--brand); letter-spacing: -0.04em; }
</style>
