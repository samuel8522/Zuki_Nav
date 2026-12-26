"""Real Chromium WebRTC, synthetic camera/microphone, local mocked signaling."""
import http.server, threading, pathlib, time, re
from playwright.sync_api import sync_playwright
root=pathlib.Path(__file__).resolve().parents[1]/"app/src/main/assets"
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        name={"/":"trail-talk.html","/index.html":"trail-talk.html","/talk.js":"trail-talk.js"}.get(self.path)
        if not name: self.send_error(404);return
        self.send_response(200);self.send_header("Content-Type","text/html" if name.endswith(".html") else "application/javascript");self.end_headers();self.wfile.write((root/name).read_bytes())
    def log_message(self,*args): pass
srv=http.server.ThreadingHTTPServer(("127.0.0.1",0),H)
threading.Thread(target=srv.serve_forever,daemon=True).start()
url=f"http://127.0.0.1:{srv.server_port}/"
init="""(()=>{let bc=new BroadcastChannel('stormtrail-test');window.TrailLan={start(){return 'ok'},stop(){},send(raw){bc.postMessage(raw)},copyCode(){}};bc.onmessage=e=>window.TrailTalk?.receive(e.data)})()"""
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path="/usr/bin/chromium",headless=True,args=["--no-sandbox","--disable-dev-shm-usage","--use-fake-ui-for-media-stream","--use-fake-device-for-media-stream","--autoplay-policy=no-user-gesture-required","--disable-features=WebRtcHideLocalIpsWithMdns"])
    ctx=browser.new_context(permissions=["camera","microphone"])
    pages=[ctx.new_page(),ctx.new_page()]
    for i,page in enumerate(pages):
        page.add_init_script(init)
        page.goto(url)
        page.locator("#name").fill("Rider "+str(i+1))
        page.locator("#mode").select_option("nearby")
        page.locator("#setup details summary").click()
        page.locator("#code").fill("local-test-room-89abcde")
        page.locator("#join").click()
    for page in pages: page.wait_for_function("document.querySelector('#status').textContent.includes('1/1 peer media connections ready')",timeout=25000)
    for page in pages:
        page.locator("#mic").click()
        page.locator("#camera").click()
    for page in pages:
        page.wait_for_function("document.querySelector('#micState').textContent.includes('1 connected rider') && document.querySelector('#cameraState').textContent.includes('1 connected rider')",timeout=15000)
        page.wait_for_function("document.querySelector('#video video')?.videoWidth>0 && document.querySelector('#video video').currentTime>0.1",timeout=20000)
    for page in pages:
        page.locator("#tapTalk").click()
        page.wait_for_function("document.querySelector('#ptt').textContent==='TALKING'")
        page.wait_for_timeout(2400)
        page.locator("#tapTalk").click()
        page.wait_for_timeout(1000)
    for page in pages:
        page.wait_for_function("(()=>{const s=document.querySelector('#mediaStats').textContent;const m=s.match(/audio (\\d+)\\/(\\d+) · video (\\d+)\\/(\\d+)/);return m&&m.slice(1).every(x=>+x>0)})()",timeout=15000)
        print(page.locator("#mediaStats").text_content())
    print("PASS: real Chromium synthetic audio RTP and two-way rendered video using local signaling.")
    for page in pages:page.locator("#leave").click()
    browser.close()
srv.shutdown()
