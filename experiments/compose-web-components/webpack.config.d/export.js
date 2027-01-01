config.experiments = { ...config.experiments, outputModule: true };
delete config.output.libraryTarget;
config.output.module = true;
config.output.library = { type: "module" };
config.plugins = config.plugins.filter(
  (plugin) => plugin.constructor.name !== "EvalSourceMapDevToolPlugin",
);
config.devtool = false;
