#include "eclipse_runtime.h"
#include <cstdio>
#include <thread>
using namespace eclipse;
static int fails=0;
#define CHECK(c,msg) do{ if(!(c)){ printf("FAIL: %s\n", msg); fails++; } else printf("ok: %s\n", msg);}while(0)
int main(){
  std::string out; auto sink=[&](OutputLevel l,const std::string& s){ out += std::to_string((int)l)+":"+s+"\n"; };
  RunLimits lim; lim.timeLimitMs=500; lim.memoryLimitBytes=8*1024*1024; Permissions p;
  auto r = run("print('hi', 1+2) warn('careful') local t = {} for i=1,10 do t[i]=i*i end print(#t, t[10])", "test.luau", lim, p, sink, nullptr);
  printf("%s", out.c_str());
  CHECK(r.status==RunStatus::Ok && out=="0:hi\t3\n1:careful\n0:10\t100\n", "print/warn");
  r = run("while true do end", "loop.luau", lim, p, sink, nullptr);
  CHECK(r.status==RunStatus::Timeout && r.elapsedMs<900, "timeout");
  r = run("while true do pcall(function() while true do end end) end", "loop2.luau", lim, p, sink, nullptr);
  CHECK(r.status==RunStatus::Timeout, "timeout survives pcall");
  r = run("local t={} for i=1,1e8 do t[i]=string.rep('x',100)..i end", "mem.luau", lim, p, sink, nullptr);
  printf("mem: %d %s peak=%zu\n",(int)r.status,r.message.c_str(), r.peakMemory);
  CHECK(r.status==RunStatus::OutOfMemory, "memory limit");
  r = run("local x = = 1", "bad.luau", lim, p, sink, nullptr);
  printf("compile: %s\n", r.message.c_str());
  CHECK(r.status==RunStatus::CompileError, "compile error");
  CHECK(compileCheck("local a = 1\nif a then\nprint(a)\n", "x")!="", "compileCheck detects missing end");
  printf("check msg: %s\n", compileCheck("local a = 1\nif a then\nprint(a)\n", "x").c_str());
  CHECK(compileCheck("local a: number = 1 print(a)", "x")=="", "type annotations ok");
  r = run("local function f() error('boom') end f()", "err.luau", lim, p, sink, nullptr);
  printf("err: %s\n", r.message.c_str());
  CHECK(r.status==RunStatus::RuntimeError, "runtime error");
  out.clear(); Permissions np; np.os=false;
  r = run("print(os == nil, debug == nil)", "perm.luau", lim, np, sink, nullptr);
  CHECK(out=="0:true\ttrue\n", "permissions remove os/debug");
  out.clear();
  r = run("local e = wait(0.05) print(e >= 0.05) task.wait(0.01) print(type(tick()))", "wait.luau", lim, p, sink, nullptr);
  CHECK(r.status==RunStatus::Ok && out=="0:true\n0:number\n", "wait/task.wait/tick");
  r = run("string = 5", "sandbox.luau", lim, p, sink, nullptr);
  r = run("print(string ~= 5) string.upper = nil", "sandbox2.luau", lim, p, sink, nullptr);
  printf("sandbox: %d %s\n",(int)r.status, r.message.c_str());
  CHECK(r.status==RunStatus::RuntimeError, "sandbox: library tables read-only");
  std::atomic<bool> cancel{false};
  std::thread th([&]{ std::this_thread::sleep_for(std::chrono::milliseconds(100)); cancel=true; });
  RunLimits lim2; lim2.timeLimitMs=5000;
  r = run("while true do end", "c.luau", lim2, p, sink, &cancel); th.join();
  CHECK(r.status==RunStatus::Cancelled && r.elapsedMs<1000, "cancel");
  lim.maxOutputLines=100;
  r = run("for i=1,1000 do print(i) end", "spam.luau", lim, p, sink, nullptr);
  CHECK(r.status==RunStatus::OutputLimit, "output limit");
  r = run("wait(10)", "w.luau", lim, p, sink, nullptr);
  CHECK(r.status==RunStatus::Timeout, "wait respects time limit");
  printf("fails=%d\n", fails); return fails;
}
