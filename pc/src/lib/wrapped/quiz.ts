/** Quiz bâti sur la carte d'un Wrapped : celui d'un ami, ou le sien pour s'entraîner. */
import { language, locale, plural, tr } from "../i18n";
import { PERSONAS, dayName, dayPart, dayParts, parsePeriod, periodLabel, type Persona } from "./stats";
import { ANONYMOUS, type Card } from "./share";

export interface Question { text: string; options: string[]; answer: number; detail: string }

const MAX_QUESTIONS = 8;

function shuffle<T>(v: T[], random: () => number): T[] {
  const a = [...v];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

/** La bonne réponse et trois leurres au plus, distincts d'elle, dans un ordre mélangé. */
function question(text: string, right: string, wrong: string[], detail: string, random: () => number): Question {
  const decoys = shuffle([...new Set(wrong.filter((w) => w !== right))], random).slice(0, 3);
  const options = shuffle([...decoys, right], random);
  return { text, options, answer: options.indexOf(right), detail };
}

/** Arrondit à un nombre qui se lit bien. */
function approx(n: number): number {
  const step = n < 100 ? 10 : n < 1000 ? 50 : 500;
  return Math.max(10, Math.floor((n + step / 2) / step) * step);
}

const minutesLabel = (m: number) => tr("{n} minutes", { n: m.toLocaleString(locale()) });
const capital = (s: string) => s[0].toUpperCase() + s.slice(1);

/** Le nom de l'ami, ou « un ami » dans la langue de l'app s'il n'en a pas donné. */
export const whoOf = (card: Card) => (ANONYMOUS.includes(card.name) ? tr("Un ami") : card.name);

export function build(card: Card, random: () => number = Math.random): Question[] {
  const p = parsePeriod(card.period);
  const period = p ? tr("en {period}", { period: periodLabel(p) }) : "";
  const who = whoOf(card);
  const ofWho = ANONYMOUS.includes(card.name) ? tr("d'un ami") : tr(/^[aeiouyéèêàâîôûh]/i.test(who) ? "d'{name}" : "de {name}", { name: who });
  const out: Question[] = [];
  const ask = (text: string, right: string, wrong: string[], detail: string) => out.push(question(text, right, wrong, detail, random));

  if (card.artists.length >= 3) {
    ask(tr("Quel est l'artiste le plus écouté {ofWho} {period} ?", { ofWho, period }), card.artists[0], card.artists.slice(1), tr("C'était {answer}.", { answer: card.artists[0] }));
  }
  const tracks = card.tracks.map((t, i) => (card.trackArtists[i] ? `${t} · ${card.trackArtists[i]}` : t));
  if (tracks.length >= 3) {
    ask(tr("Quel est le titre numéro un {ofWho} {period} ?", { ofWho, period }), tracks[0], tracks.slice(1), tr("Le titre numéro un : {answer}.", { answer: tracks[0] }));
  }
  if (card.minutes >= 10) {
    ask(tr("Environ combien de minutes de musique {who} a écoutées {period} ?", { who, period }), minutesLabel(approx(card.minutes)),
      [0.5, 0.7, 1.6, 2.4].map((k) => minutesLabel(approx(Math.floor(card.minutes * k)))), tr("Exactement {answer}.", { answer: minutesLabel(card.minutes) }));
  }
  ask(tr("À quel moment de la journée {who} écoute le plus de musique ?", { who }), dayPart(card.peakHour), dayParts(), tr("Le pic d'écoute se situe vers {h} h.", { h: card.peakHour }));
  const day = dayName(card.peakDay - 1);
  ask(tr("Quel jour de la semaine {who} écoute le plus de musique ?", { who }), capital(day), [0, 1, 2, 3, 4, 5, 6].map((d) => capital(dayName(d))), tr("C'est le {day}.", { day }));
  if (card.artistCount >= 3) {
    const n = card.artistCount;
    ask(tr("Combien d'artistes différents {who} a écoutés {period} ?", { who, period }), `${n}`, [0.4, 0.6, 1.5, 2.2].map((k) => `${Math.max(1, Math.floor(n * k))}`), tr("Il y en a eu {n}.", { n }));
  }
  if (card.streak >= 3) {
    const n = card.streak;
    ask(tr("Quelle est la plus longue série de jours d'affilée avec de la musique chez {who} ?", { who }), plural(n, "jour", "jours"),
      [Math.floor(n / 2), n + 3, n * 2, n - 2].map((k) => plural(Math.max(1, k), "jour", "jours")), tr("Une série de {n} jours.", { n }));
  }
  const persona = PERSONAS[card.persona];
  ask(tr("Quel type d'auditeur est {who} ?", { who }), tr(persona.title), (Object.keys(PERSONAS) as Persona[]).map((k) => tr(PERSONAS[k].title)), tr(persona.tagline));
  return out.slice(0, MAX_QUESTIONS);
}

export function verdict(score: number, total: number): string {
  const r = total ? score / total : 0;
  if (r >= 1) return tr("Parfait. Tu connais ses goûts par cœur.");
  if (r >= 0.75) return tr("Bravo, tu es un vrai pote.");
  if (r >= 0.5) return tr("Pas mal du tout. Il te reste des choses à découvrir.");
  if (r >= 0.25) return tr("Hmm. Vous devriez écouter de la musique ensemble.");
  return tr("Aucune idée de ses goûts. Il est temps de lancer une session Unison !");
}
