const byId = (id) => document.getElementById(id);
const examples = {
  kotlin: {
    path: "TaskStore.kt",
    source: `package dev.kbroom.tasks

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Task(
    val id: Long,
    val title: String,
    val completed: Boolean = false,
)

interface TaskStore {
    val tasks: StateFlow<List<Task>>

    fun add(title: String)
    fun toggle(id: Long)
    fun remove(id: Long)
}

class InMemoryTaskStore : TaskStore {
    private val state = MutableStateFlow<List<Task>>(emptyList())
    private var nextId = 0L

    override val tasks = state.asStateFlow()

    override fun add(title: String) {
        require(title.isNotBlank())
        val task = Task(nextId++, title)
        state.update { it + task }
    }

    override fun toggle(id: Long) {
        state.update { items ->
            items.map { task ->
                if (task.id == id) {
                    task.copy(completed = !task.completed)
                } else task
            }
        }
    }

    override fun remove(id: Long) {
        state.update { items ->
            items.filterNot { it.id == id }
        }
    }
}

fun main() {
    val store = InMemoryTaskStore()
    store.add("Explore Compose islands")
    store.add("Wrap CodeFile")
    store.toggle(0)
    println(store.tasks.value)
}
`
  },
  typescript: {
    path: "task-store.ts",
    source: `import { Context, Effect, Layer, Ref, Schema } from "effect";

const Task = Schema.Struct({
  id: Schema.Number,
  title: Schema.String,
  completed: Schema.Boolean,
});
type Task = typeof Task.Type;

class TaskStore extends Context.Service<TaskStore, {
  readonly all: Effect.Effect<readonly Task[]>;
  readonly add: (title: string) => Effect.Effect<Task>;
  readonly toggle: (id: number) => Effect.Effect<void>;
}>()("TaskStore") {
  static readonly layer = Layer.effect(
    TaskStore,
    Effect.gen(function* () {
      const tasks = yield* Ref.make<readonly Task[]>([]);
      const sequence = yield* Ref.make(0);

      const add = Effect.fn(function* (title: string) {
        const id = yield* Ref.getAndUpdate(sequence, n => n + 1);
        const task = { id, title, completed: false };
        yield* Ref.update(tasks, items => [...items, task]);
        return task;
      });

      const toggle = (id: number) =>
        Ref.update(tasks, items => items.map(task =>
          task.id === id
            ? { ...task, completed: !task.completed }
            : task
        ));

      return { all: Ref.get(tasks), add, toggle };
    }),
  );
}

const program = Effect.gen(function* () {
  const store = yield* TaskStore;
  const task = yield* store.add("Compose islands");
  yield* store.toggle(task.id);
  return yield* store.all;
});

Effect.runPromise(Effect.provide(program, TaskStore.layer));
`
  },
  rust: {
    path: "task_store.rs",
    source: `use std::collections::BTreeMap;

#[derive(Debug, Clone)]
pub struct Task {
    pub id: u64,
    pub title: String,
    pub completed: bool,
}

#[derive(Default)]
pub struct TaskStore {
    next_id: u64,
    tasks: BTreeMap<u64, Task>,
}

impl TaskStore {
    pub fn add(&mut self, title: impl Into<String>) -> u64 {
        let id = self.next_id;
        self.next_id += 1;
        self.tasks.insert(id, Task {
            id,
            title: title.into(),
            completed: false,
        });
        id
    }

    pub fn toggle(&mut self, id: u64) -> Option<&Task> {
        let task = self.tasks.get_mut(&id)?;
        task.completed = !task.completed;
        Some(task)
    }

    pub fn remove(&mut self, id: u64) -> Option<Task> {
        self.tasks.remove(&id)
    }

    pub fn tasks(&self) -> impl Iterator<Item = &Task> {
        self.tasks.values()
    }
}

fn main() {
    let mut store = TaskStore::default();
    let task = store.add("Try CodeFile in the browser");
    store.toggle(task);
    for task in store.tasks() {
        println!("{task:?}");
    }
}
`
  }
};
try {
  await import("./code-element.js");
  const code = document.createElement("compose-code");
  code.id = "code";
  let mounts = 0;
  let disposals = 0;
  let marked = 0;
  const loadSample = () => {
    const language = byId("language").value;
    const sample = examples[language];
    code.props = { ...sample, language, markedLine: 0 };
    byId("source").value = sample.source;
    marked = 0;
    code.scrollToLine(1);
  };
  code.addEventListener("linechange", ({ detail }) => {
    byId("line-state").textContent = `Line ${detail.line}`;
  });
  code.addEventListener("highlightchange", ({ detail }) => {
    const node = byId("highlight");
    node.textContent = `${detail.status} · ${detail.tokens} tokens`;
    node.classList.toggle("good", detail.status === "Ready");
  });
  code.addEventListener("compositionlifecycle", ({ detail }) => {
    if (detail.mounted) mounts++;
    else disposals++;
    byId("lifecycle").textContent = `Mounts ${mounts} · Disposals ${disposals}`;
  });
  code.dark = true;
  loadSample();
  byId("stage").replaceChildren(code);
  byId("language").onchange = loadSample;
  byId("theme").onchange = () => { code.theme = byId("theme").value; };
  byId("appearance").onclick = () => { code.dark = !code.dark; };
  byId("jump").onclick = () => code.scrollToLine(Number(byId("line").value));
  byId("mark").onclick = () => {
    const line = Number(byId("line").value);
    marked = marked === line ? 0 : line;
    code.markedLine = marked;
    if (marked) code.scrollToLine(marked);
  };
  byId("apply").onclick = () => { code.source = byId("source").value; };
  byId("reset").onclick = loadSample;
  byId("detach").onclick = () => {
    if (code.isConnected) code.remove();
    else byId("stage").append(code);
  };
} catch (error) {
  byId("error").textContent = String(error);
  throw error;
}
