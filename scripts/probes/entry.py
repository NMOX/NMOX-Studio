p='editor/src/test/java/org/nmox/studio/editor/debug/dap/RealJsDebugIntegrationTest.java'; s=open(p,encoding='utf-8').read()
def r(a,b):
    global s
    assert s.count(a)==1,(s.count(a),a); s=s.replace(a,b)
r('''    @Test
    @DisplayName("a runtime that is the whole command (npm run dev)''','''    @org.junit.jupiter.api.RepeatedTest(30)
    @DisplayName("a runtime that is the whole command (npm run dev)''')
i=s.index('private static final class PlatformChildSession')
a='''                    hits.add(ReportedPaths.of(top) + ":" + top.getInt("line"));
'''
j=s.index(a,i)
s=s[:j]+'''                    System.out.println("PROBE stopped " + top.getInt("line") + " " + stopped.getJSONObject("body"));
                    if (top.getInt("line") == 1) {
                        client.request("continue", new JSONObject().put("threadId", thread));
                        JSONObject again = client.awaitEvent("stopped");
                        client.request("stackTrace", new JSONObject().put("threadId", thread));
                        JSONObject next = client.awaitResponse("stackTrace").getJSONObject("body").getJSONArray("stackFrames").getJSONObject(0);
                        System.out.println("PROBE then " + next.getInt("line") + " " + again.getJSONObject("body"));
                    }
'''+s[j:]

r('private static boolean npmPresent() {','private static boolean npmPresent() {\n        if (true) { return true; }')
open(p,'w',encoding='utf-8',newline='\n').write(s)
