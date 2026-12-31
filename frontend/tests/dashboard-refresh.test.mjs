import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import test from "node:test";
import vm from "node:vm";
import ts from "typescript";

const source = readFileSync(new URL("../src/pages/DashboardPage.tsx", import.meta.url), "utf8");
const handlers = source.slice(source.indexOf("const refresh = useCallback"), source.indexOf("const percentage = disk"));
const code = ts.transpile(handlers + ";globalThis.handlers = {refresh,handleServiceControl}", {target:ts.ScriptTarget.ES2022});

for (const action of ["start", "stop", "restart"]) {
  test(action + " supersedes a slow poll without replaying the command", async () => {
    const noop = () => {};
    let release, reads = 0, posts = 0;
    const displayed = [];
    const context = {
      useCallback: f => f, useEffect: noop, mounted: {current:true}, generation:{current:0},
      fetching:{current:false}, controlling:{current:false}, setRefreshing:noop,
      setInitialLoading:noop, setDisk:noop, setDiskError:noop, setUpdatedAt:noop,
      setDashboardError:noop, setPendingAction:noop, setData: data => displayed.push(data),
      t: key => key, info:noop, toastError:assert.fail, getErrorMessage:String, confirm:async () => true,
      api: {
        async get(url) {
          if (!url.includes("dashboard")) return {};
          if (++reads !== 1) return "new";
          await new Promise(resolve => { release = resolve; });
          return "old";
        },
        async post() { posts++; }
      }
    };
    vm.runInNewContext(code,context);
    const old = context.handlers.refresh();
    await context.handlers.refresh();
    await context.handlers.handleServiceControl(action);
    release();
    await old;
    assert.equal(posts,1);
    assert.equal(reads,2);
    assert.deepEqual(displayed,["new"]);
  });
}
