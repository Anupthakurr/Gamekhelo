declare const Arena: {
  games: string[];
  create(id: string): Record<string, unknown>;
  actions(state: Record<string, unknown>): Array<Record<string, unknown>>;
  apply(state: Record<string, unknown>, requested: Record<string, unknown>, die?: number): Record<string, unknown>;
  bot(state: Record<string, unknown>, random?: () => number): Record<string, unknown>;
};
export default Arena;
