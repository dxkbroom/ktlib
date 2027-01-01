const first = document.querySelector("#first");
const second = document.querySelector("#second");
const value = document.querySelector("#value");
const status = document.querySelector("#status");
let events = 0;
let mounts = 0;
let disposals = 0;
function show() {
  status.value = `First: ${first.value} · Second: ${second.value}\nChanges: ${events} · Mounts: ${mounts} · Disposals: ${disposals}`;
}
for (const element of [first, second]) {
  element.addEventListener("valuechange", ({ detail }) => {
    events++;
    if (element === first) value.value = detail.value;
    show();
  });
  element.addEventListener("compositionlifecycle", ({ detail }) => {
    if (detail.mounted) mounts++;
    else disposals++;
    show();
  });
}
await import("./elements.js");
show();
document.querySelector("#apply").onclick = () => { first.value = value.value; show(); };
document.querySelector("#theme").onclick = () => { first.dark = !first.dark; };
document.querySelector("#step").onclick = () => { first.step *= 2; };
document.querySelector("#toggle").onclick = () => {
  if (first.isConnected) first.remove();
  else document.querySelector("#first-slot").append(first);
  show();
};
