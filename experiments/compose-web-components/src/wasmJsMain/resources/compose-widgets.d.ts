declare const codeMountBrand: unique symbol;
export type HighlightStatus = "Loading" | "Ready" | "Unavailable";
export type CodeMount = { readonly [codeMountBrand]: true };

export function mountCode(
  container: HTMLElement,
  path: string,
  source: string,
  language: string,
  dark: boolean,
  theme: string,
  markedLine: number,
  onLine: (line: number) => void,
  onHighlight: (status: HighlightStatus, tokens: number) => void,
  onLifecycle: (mounted: boolean) => void,
): CodeMount;

export function updateCode(
  mount: CodeMount,
  path: string,
  source: string,
  language: string,
  dark: boolean,
  theme: string,
  markedLine: number,
): void;

export function scrollCode(mount: CodeMount, line: number): void;
export function readCodeLine(mount: CodeMount): number;
