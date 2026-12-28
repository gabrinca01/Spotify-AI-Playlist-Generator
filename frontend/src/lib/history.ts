export type GenerationHistoryItem = {
  prompt: string;
  timestamp: string;
  status: "success" | "error" | "clarification";
  playlistTitle?: string;
};

export type RetrievalHistoryItem = {
  query: string;
  timestamp: string;
  outcome: string;
};

const GENERATION_KEY = "playlist-generation-history";
const RETRIEVAL_KEY = "preference-retrieval-history";

function read<T>(key: string): T[] {
  try {
    const raw = sessionStorage.getItem(key);
    return raw ? (JSON.parse(raw) as T[]) : [];
  } catch {
    return [];
  }
}

function write<T>(key: string, items: T[]): void {
  sessionStorage.setItem(key, JSON.stringify(items.slice(0, 20)));
}

export function loadGenerationHistory(): GenerationHistoryItem[] {
  return read<GenerationHistoryItem>(GENERATION_KEY);
}

export function pushGenerationHistory(item: GenerationHistoryItem): GenerationHistoryItem[] {
  const next = [item, ...loadGenerationHistory()];
  write(GENERATION_KEY, next);
  return next;
}

export function loadRetrievalHistory(): RetrievalHistoryItem[] {
  return read<RetrievalHistoryItem>(RETRIEVAL_KEY);
}

export function pushRetrievalHistory(item: RetrievalHistoryItem): RetrievalHistoryItem[] {
  const next = [item, ...loadRetrievalHistory()];
  write(RETRIEVAL_KEY, next);
  return next;
}
