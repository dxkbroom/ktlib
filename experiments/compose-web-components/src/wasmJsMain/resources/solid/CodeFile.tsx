import { createEffect, onSettled } from "solid-js";
import type { JSX } from "@solidjs/web";
import { mountCode, updateCode, scrollCode, readCodeLine } from "../compose-widgets.js";
import type { CodeMount, HighlightStatus } from "../compose-widgets.js";

export interface CodeFileController {
  readonly firstVisibleLine: number | undefined;
  scrollToLine(line: number): void;
}

export interface HighlightState {
  readonly status: HighlightStatus;
  readonly tokens: number;
}

export interface CodeFileProps {
  path: string;
  source: string;
  language: string;
  dark?: boolean;
  theme?: string;
  markedLine?: number;
  class?: string;
  style?: JSX.CSSProperties;
  onLineChange?: (line: number) => void;
  onHighlightChange?: (state: HighlightState) => void;
  onLifecycle?: (mounted: boolean) => void;
  onController?: (controller: CodeFileController | undefined) => void;
}

export function CodeFile(props: CodeFileProps) {
  let container!: HTMLDivElement;
  let instance: CodeMount | undefined;

  const inputs = () => [
    props.path,
    props.source,
    props.language,
    props.dark ?? false,
    props.theme ?? "",
    props.markedLine ?? 0,
  ] as const;

  onSettled(() => {
    let active = true;
    instance = mountCode(
      container,
      ...inputs(),
      (line) => { if (active) props.onLineChange?.(line); },
      (status, tokens) => { if (active) props.onHighlightChange?.({ status, tokens }); },
      (mounted) => props.onLifecycle?.(mounted),
    );
    props.onController?.({
      get firstVisibleLine() {
        return instance ? readCodeLine(instance) : undefined;
      },
      scrollToLine(line) {
        if (!Number.isInteger(line) || line < 1 || line > 2147483647) {
          throw new RangeError("Expected a positive one-based line number");
        }
        if (instance) scrollCode(instance, line);
      },
    });

    return () => {
      active = false;
      instance = undefined;
      container.replaceChildren();
      props.onController?.(undefined);
    };
  });

  createEffect(inputs, (values) => {
    if (instance) updateCode(instance, ...values);
  });

  return <div ref={container} class={props.class} style={props.style} />;
}
