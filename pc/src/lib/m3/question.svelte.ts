export interface Question {
  title: string; text?: string; yes: string; danger?: boolean;
  /** Avec un champ à remplir : ce qu'il demande. */
  field?: string;
}

/** Une question qui attend une réponse : une confirmation, ou un nom à écrire. */
class DialogStore {
  open = $state.raw<Question | null>(null);
  text = $state("");
  private done?: (yes: boolean) => void;

  ask(q: Question): Promise<boolean> {
    this.done?.(false);
    this.open = q;
    return new Promise((ok) => (this.done = ok));
  }

  /** Le texte écrit, sans espaces autour, ou null si l'on renonce. */
  async write(q: Question & { field: string }, value = ""): Promise<string | null> {
    this.text = value;
    return (await this.ask(q)) ? this.text.trim() || null : null;
  }

  answer(yes: boolean) {
    this.done?.(yes);
    this.done = undefined;
    this.open = null;
  }
}

export const dialog = new DialogStore();
