/*
 * Copyright (c) 2022-2024 lax1dude. All Rights Reserved.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 * IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT,
 * INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT
 * NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY,
 * WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * 
 */

package net.lax1dude.eaglercraft.internal;

import java.net.URI;
import java.net.URISyntaxException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;

import org.teavm.interop.Import;
import org.teavm.jso.JSBody;
import org.teavm.jso.JSFunctor;
import org.teavm.jso.JSObject;
import org.teavm.jso.JSProperty;
import org.teavm.jso.browser.Storage;
import org.teavm.jso.browser.Window;
import org.teavm.jso.canvas.CanvasRenderingContext2D;
import org.teavm.jso.canvas.ImageData;
import org.teavm.jso.core.JSString;
import org.teavm.jso.dom.html.HTMLCanvasElement;
import org.teavm.jso.dom.html.HTMLDocument;
import org.teavm.jso.typedarrays.ArrayBuffer;
import org.teavm.jso.typedarrays.Uint8Array;
import org.teavm.jso.typedarrays.Uint8ClampedArray;

import net.lax1dude.eaglercraft.Base64;
import net.lax1dude.eaglercraft.internal.buffer.ByteBuffer;
import net.lax1dude.eaglercraft.internal.buffer.MemoryStack;
import net.lax1dude.eaglercraft.internal.buffer.WASMGCBufferAllocator;
import net.lax1dude.eaglercraft.internal.buffer.WASMGCDirectArrayConverter;
import net.lax1dude.eaglercraft.internal.wasm_gc_teavm.BetterJSStringConverter;
import net.lax1dude.eaglercraft.internal.wasm_gc_teavm.ClientMain;
import net.lax1dude.eaglercraft.internal.wasm_gc_teavm.TeaVMUtils;

public class PlatformApplication {

	public static void openLink(String url) {
		if(url.indexOf(':') == -1) {
			url = "http://" + url;
		}
		URI parsedURL;
		try {
			parsedURL = new URI(url);
		}catch(URISyntaxException ex) {
			PlatformRuntime.logger.error("Refusing to open invalid URL: {}", url);
			return;
		}
		try {
			PlatformRuntime.win.open(parsedURL.toString(), "_blank", "noopener,noreferrer");
		}catch(Throwable t) {
			PlatformRuntime.logger.error("Exception opening link!");
		}
	}

	public static void setClipboard(String text) {
		long start = PlatformRuntime.steadyTimeMillis();
		boolean b = false;
		try {
			b = setClipboard0(BetterJSStringConverter.stringToJS(text));
		}catch(Throwable t) {
			PlatformRuntime.logger.error("Exception setting clipboard data");
		}
		if(!b) {
			try {
				Window.prompt("Here is the text you're trying to copy:", text);
			}catch(Throwable t2) {
			}
		}
		if(PlatformRuntime.steadyTimeMillis() - start > 500l) {
			PlatformInput.unpressCTRL = true;
		}
	}

	@Import(module = "platformApplication", name = "setClipboard")
	private static native boolean setClipboard0(JSString str);

	public static String getClipboard() {
		long start = PlatformRuntime.steadyTimeMillis();
		String ret = null;
		try {
			ret = BetterJSStringConverter.stringFromJS(getClipboard0());
		}catch(Throwable t) {
			PlatformRuntime.logger.error("Exception getting clipboard data");
		}
		if(ret == null) {
			try {
				ret = Window.prompt("Please enter the text to paste:");
			}catch(Throwable t2) {
			}
		}
		if(PlatformRuntime.steadyTimeMillis() - start > 500l) {
			PlatformInput.unpressCTRL = true;
		}
		return ret != null ? ret : "";
	}

	@Import(module = "platformApplication", name = "getClipboard")
	private static native JSString getClipboard0();

	public static void setLocalStorage(String name, byte[] data) {
		setLocalStorage(name, data, true);
	}

	public static void setLocalStorage(String name, byte[] data, boolean hooks) {
		IClientConfigAdapter adapter = PlatformRuntime.getClientConfigAdapter();
		String eagName = adapter.getLocalStorageNamespace() + "." + name;
		String b64 = data != null ? Base64.encodeBase64String(data) : null;
		try {
			Storage s = Window.current().getLocalStorage();
			if(s != null) {
				if(b64 != null) {
					s.setItem(eagName, b64);
				}else {
					s.removeItem(eagName);
				}
			}
		}catch(Throwable t) {
		}
		if(hooks) {
			adapter.getHooks().callLocalStorageSavedHook(name, b64);
		}
	}

	public static byte[] getLocalStorage(String name) {
		return getLocalStorage(name, true);
	}

	public static byte[] getLocalStorage(String name, boolean hooks) {
		IClientConfigAdapter adapter = PlatformRuntime.getClientConfigAdapter();
		String eagName = adapter.getLocalStorageNamespace() + "." + name;
		byte[] hooked = null;
		if(hooks) {
			String hookedStr = adapter.getHooks().callLocalStorageLoadHook(eagName);
			if(hookedStr != null) {
				try {
					hooked = Base64.decodeBase64(hookedStr);
				}catch(Throwable t) {
					PlatformRuntime.logger.error("Invalid Base64 recieved from local storage hook!");
					hooked = null;
				}
			}
		}
		if(hooked == null) {
			try {
				Storage s = Window.current().getLocalStorage();
				if(s != null) {
					String str = s.getItem(eagName);
					if(str != null) {
						return Base64.decodeBase64(str);
					}else {
						return null;
					}
				}else {
					return null;
				}
			}catch(Throwable t) {
				return null;
			}
		}else {
			return hooked;
		}
	}

	public static void setResetSettingsCallbackWASM() {
		setResetSettingsCallbackWASM0().call(ClientMain::resetSettings);
	}

	@JSFunctor
	private static interface JSWASMResetSettingsCallback extends JSObject {
		void callback();
	}

	private static interface JSWASMResetSettingsCallbackInterface extends JSObject {
		void call(JSWASMResetSettingsCallback callback);
	}

	@Import(module = "platformApplication", name = "setResetSettingsCallback")
	private static native JSWASMResetSettingsCallbackInterface setResetSettingsCallbackWASM0();

	public static void displayFileChooser(String mime, String ext) {
		displayFileChooser0(BetterJSStringConverter.stringToJS(mime), BetterJSStringConverter.stringToJS(ext));
	}

	@Import(module = "platformApplication", name = "displayFileChooser")
	private static native void displayFileChooser0(JSString mime, JSString ext);

	@Import(module = "platformApplication", name = "fileChooserHasResult")
	public static native boolean fileChooserHasResult();

	public static FileChooserResult getFileChooserResult() {
		JSFileChooserResult jsResult = getFileChooserResult0();
		if(jsResult != null) {
			return new FileChooserResult(jsResult.getFileName(),
					WASMGCDirectArrayConverter.externU8ArrayToByteArray(new Uint8Array(jsResult.getFileData())));
		}else {
			return null;
		}
	}

	private interface JSFileChooserResult extends JSObject {

		@JSProperty
		String getFileName();

		@JSProperty
		ArrayBuffer getFileData();

	}

	@Import(module = "platformApplication", name = "getFileChooserResult")
	private static native JSFileChooserResult getFileChooserResult0();

	@Import(module = "platformApplication", name = "clearFileChooserResult")
	public static native void clearFileChooserResult();

	@Import(module = "platformApplication", name = "getFaviconURL")
	public static native JSString faviconURLTeaVM();

	public static void showPopup(String msg) {
		Window.alert(msg);
	}

	@JSBody(params = { "doc", "str" }, script = "doc.write(str);doc.close();")
	private static native void documentWrite(HTMLDocument doc, String str);

	public static void openCreditsPopup(String text) {
		Window currentWin = PlatformRuntime.win;
		
		int w = (int)(850 * PlatformInput.getDPI());
		int h = (int)(700 * PlatformInput.getDPI());
		
		int x = (currentWin.getScreen().getWidth() - w) / 2;
		int y = (currentWin.getScreen().getHeight() - h) / 2;
		
		Window newWin = Window.current().open("", "_blank", "top=" + y + ",left=" + x + ",width=" + w + ",height=" + h + ",menubar=0,status=0,titlebar=0,toolbar=0");
		if(newWin == null || TeaVMUtils.isNotTruthy(newWin)) {
			Window.alert("ERROR: Popup blocked!\n\nPlease make sure you have popups enabled for this site!");
			return;
		}

		newWin.focus();
		documentWrite(newWin.getDocument(), "<!DOCTYPE html><html><head><meta charset=\"UTF-8\" />"
				+ "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" /><title>EaglercraftX 1.8 Credits</title>"
				+ "<link type=\"image/png\" rel=\"shortcut icon\" href=\""
				+ BetterJSStringConverter.stringFromJS(PlatformApplication.faviconURLTeaVM()) + "\" />"
				+ "</head><body><pre style=\"font:15px Consolas,monospace;\">" + text + "</pre></body></html>");
	}

	public static void downloadFileWithName(String str, byte[] dat) {
		MemoryStack.push();
		try {
			downloadFileWithNameTeaVM(BetterJSStringConverter.stringToJS(str), WASMGCDirectArrayConverter.byteArrayToStackU8Array(dat));
		}finally {
			MemoryStack.pop();
		}
	}

	@Import(module = "platformApplication", name = "downloadFileWithNameU8")
	public static native void downloadFileWithNameTeaVM(JSString str, Uint8Array dat);

	@Import(module = "platformApplication", name = "downloadFileWithNameA")
	public static native void downloadFileWithNameTeaVM(JSString str, ArrayBuffer dat);

	private static final DateFormat dateFormatSS = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss");

	@JSBody(params = { }, script = "return { willReadFrequently: true };")
	static native JSObject youEagler();

	public static String saveScreenshot() {
		PlatformOpenGL._wglBindFramebuffer(0x8D40, null);
		int w = PlatformInput.getWindowWidth();
		int h = PlatformInput.getWindowHeight();
		ByteBuffer buf = PlatformRuntime.allocateByteBuffer(w * h * 4);
		PlatformOpenGL._wglReadPixels(0, 0, w, h, 6408, 5121, buf);
		for(int i = 3, l = buf.remaining(); i < l; i += 4) {
			buf.put(i, (byte)0xFF);
		}
		String name = "screenshot_" + dateFormatSS.format(new Date()).toString() + ".png";
		HTMLCanvasElement copyCanvas = (HTMLCanvasElement) Window.current().getDocument().createElement("canvas");
		copyCanvas.setWidth(w);
		copyCanvas.setHeight(h);
		CanvasRenderingContext2D ctx = (CanvasRenderingContext2D) copyCanvas.getContext("2d", youEagler());
		ImageData imgData = ctx.createImageData(w, h);
		Uint8ClampedArray dest = imgData.getData();
		int ww = w * 4;
		for(int i = 0, j; i < h; ++i) {
			j = (h - i - 1) * ww;
			buf.limit(j + ww);
			buf.position(j);
			dest.set(WASMGCBufferAllocator.getUnsignedClampedByteBufferView(buf), i * ww);
		}
		ctx.putImageData(imgData, 0, 0);
		PlatformRuntime.freeByteBuffer(buf);
		downloadScreenshotWithNameTeaVM(BetterJSStringConverter.stringToJS(name), copyCanvas);
		return name;
	}

	@Import(module = "platformApplication", name = "downloadScreenshot")
	private static native void downloadScreenshotWithNameTeaVM(JSString str, HTMLCanvasElement cvs);

	@Import(module = "platformApplication", name = "showDebugConsole")
	public static native void showDebugConsole();

	public static void addLogMessage(String text, boolean err) {
	}

	@Import(module = "platformApplication", name = "isShowingDebugConsole")
	public static native boolean isShowingDebugConsole();

	@JSBody(params = { "str" }, script = "window.minecraftServer = str;")
	public static native void setMCServerWindowGlobal(String str);
@JSFunctor
	public static interface ModDrawStringFn extends JSObject {
		void call(String text, int x, int y, int color);
	}

	@JSFunctor
	public static interface ModDrawRectFn extends JSObject {
		void call(int left, int top, int right, int bottom, int color);
	}

	@JSFunctor
	public static interface ModChatFn extends JSObject {
		void call(String msg);
	}

	@JSFunctor
	public static interface ModGetNumberFn extends JSObject {
		double call();
	}

	@JSFunctor
	public static interface ModGetStringFn extends JSObject {
		String call();
	}

	@JSFunctor
	public static interface ModEngineActionFn extends JSObject {
		void call(String action, String a1, String a2, String a3, double n1, double n2);
	}

	@JSFunctor
	public static interface ModEngineQueryFn extends JSObject {
		double call(String query, double arg);
	}

	@JSBody(params = { "drawStr", "drawRect", "chat", "sendChat", "getFPS", "getX", "getY", "getZ", "getYaw", "getPitch", "getPlayerName", "isInWorld", "engineAct", "engineQry" }, script =
			"window.__eaglerModsList = window.__eaglerModsList || [];" +
			"window.__eaglerModListeners = window.__eaglerModListeners || {};" +
			"window.__eaglerCustomItems = window.__eaglerCustomItems || {};" +
			"window.__eaglerCustomBlocks = window.__eaglerCustomBlocks || {};" +
			"window.__eaglerCustomEntities = window.__eaglerCustomEntities || {};" +
			"window.EaglerAPI = {" +
			"  drawString: function(t, x, y, c) { drawStr(String(t), x | 0, y | 0, c | 0); }," +
			"  drawRect: function(l, t, r, b, c) { drawRect(l | 0, t | 0, r | 0, b | 0, c | 0); }," +
			"  chat: function(m) { chat(String(m)); }," +
			"  sendChat: function(m) { sendChat(String(m)); }," +
			"  getFPS: function() { return getFPS(); }," +
			"  getX: function() { return getX(); }," +
			"  getY: function() { return getY(); }," +
			"  getZ: function() { return getZ(); }," +
			"  getYaw: function() { return getYaw(); }," +
			"  getPitch: function() { return getPitch(); }," +
			"  getPlayerName: function() { return getPlayerName(); }," +
			"  isInWorld: function() { return isInWorld() > 0.5; }," +
			"  on: function(ev, fn) { if (typeof fn === 'function') { (window.__eaglerModListeners[ev] = window.__eaglerModListeners[ev] || []).push(fn); } }," +
			"  perf: {" +
			"    setMaxParticles: function(n) { engineAct('perf:maxParticles', '', '', '', Number(n), 0); }," +
			"    getMaxParticles: function() { return engineQry('perf:maxParticles', 0); }," +
			"    setEntityDistance: function(d) { engineAct('perf:entityDistance', '', '', '', Number(d), 0); }," +
			"    getEntityDistance: function() { return engineQry('perf:entityDistance', 0); }," +
			"    setShadows: function(b) { engineAct('perf:shadows', '', '', '', b ? 1 : 0, 0); }," +
			"    setParticles: function(b) { engineAct('perf:particles', '', '', '', b ? 1 : 0, 0); }," +
			"    setDynamicFPS: function(b, idleFps) { engineAct('perf:dynamicFps', '', '', '', b ? 1 : 0, Number(idleFps || 15)); }," +
			"    getCulledEntities: function() { return engineQry('perf:culledEntities', 0); }," +
			"    getLoadedEntities: function() { return engineQry('perf:loadedEntities', 0); }," +
			"    getParticleCount: function() { return engineQry('perf:particleCount', 0); }," +
			"    getUsedMemoryMB: function() { return engineQry('perf:usedMemMB', 0); }" +
			"  }," +
			"  registerItem: function(def) {" +
			"    if (!def || !def.id) return;" +
			"    window.__eaglerCustomItems[def.id] = def;" +
			"    engineAct('registerItem', String(def.id), String(def.name || def.id), String(def.texture || ''), Number(def.damage || 1), Number(def.maxStack || 64));" +
			"    if (typeof def.onUse === 'function') EaglerAPI.on('item:use:' + def.id, def.onUse);" +
			"    if (typeof def.onAttack === 'function') EaglerAPI.on('item:attack:' + def.id, def.onAttack);" +
			"  }," +
			"  giveItem: function(id, count) {" +
			"    var def = window.__eaglerCustomItems[id];" +
			"    if (!def) { chat('§cBilinmeyen ozel esya: ' + id); return; }" +
			"    var cnt = (count || 1) | 0;" +
			"    var safeName = String(def.name || id).replace(/\"/g, '\\\\\"');" +
			"    var base = def.baseItem || 'minecraft:diamond_sword';" +
			"    var dmg = Number(def.damage || 1);" +
			"    var nbt = '{EaglerModItem:\"' + id + '\",Unbreakable:1b,display:{Name:\\'{\"text\":\"' + safeName + '\",\"italic\":false}\\'},AttributeModifiers:[{AttributeName:\"generic.attackDamage\",Name:\"generic.attackDamage\",Amount:' + dmg + ',Operation:0,UUIDLeast:912341,UUIDMost:44123,Slot:\"mainhand\"}]}';" +
			"    sendChat('/give @p ' + base + nbt + ' ' + cnt);" +
			"  }," +
			"  registerBlock: function(def) {" +
			"    if (!def || !def.id) return;" +
			"    window.__eaglerCustomBlocks[def.id] = def;" +
			"    engineAct('registerBlock', String(def.id), String(def.name || def.id), String(def.texture || ''), Number(def.hardness || 1.5), 0);" +
			"    if (typeof def.onPlace === 'function') EaglerAPI.on('block:place:' + def.id, def.onPlace);" +
			"    if (typeof def.onBreak === 'function') EaglerAPI.on('block:break:' + def.id, def.onBreak);" +
			"    if (typeof def.onInteract === 'function') EaglerAPI.on('block:interact:' + def.id, def.onInteract);" +
			"  }," +
			"  giveBlock: function(id, count) {" +
			"    var def = window.__eaglerCustomBlocks[id];" +
			"    if (!def) { chat('§cBilinmeyen ozel blok: ' + id); return; }" +
			"    var cnt = (count || 1) | 0;" +
			"    var safeName = String(def.name || id).replace(/\"/g, '\\\\\"');" +
			"    var base = def.baseBlock || 'minecraft:stone';" +
			"    var nbt = '{EaglerModBlock:\"' + id + '\",display:{Name:\\'{\"text\":\"' + safeName + '\",\"italic\":false}\\'}}';" +
			"    sendChat('/give @p ' + base + nbt + ' ' + cnt);" +
			"  }," +
			"  placeBlock: function(id, x, y, z) {" +
			"    var bx = Math.floor(x), by = Math.floor(y), bz = Math.floor(z);" +
			"    sendChat('/setblock ' + bx + ' ' + by + ' ' + bz + ' minecraft:stone');" +
			"    engineAct('placeBlock', String(id), bx + ',' + by + ',' + bz, '', 0, 0);" +
			"  }," +
			"  registerEntity: function(def) {" +
			"    if (!def || !def.id) return;" +
			"    window.__eaglerCustomEntities[def.id] = def;" +
			"    if (def.texture) engineAct('registerTexture', 'entity_' + def.id, String(def.texture), '', 0, 0);" +
			"    engineAct('registerEntity', String(def.id), String(def.name || def.id), String(def.model || 'biped'), Number(def.scale || 1.0), Number(def.health || 20.0));" +
			"  }," +
			"  spawnEntity: function(id, x, y, z) {" +
			"    var def = window.__eaglerCustomEntities[id];" +
			"    if (!def) { chat('§cBilinmeyen ozel varlik: ' + id); return; }" +
			"    var sx = (x !== undefined) ? Number(x).toFixed(2) : getX().toFixed(2);" +
			"    var sy = (y !== undefined) ? Number(y).toFixed(2) : getY().toFixed(2);" +
			"    var sz = (z !== undefined) ? Number(z).toFixed(2) : getZ().toFixed(2);" +
			"    var safeName = String(def.name || id).replace(/\"/g, '\\\\\"');" +
			"    var base = def.baseMob || 'minecraft:zombie';" +
			"    var hp = Number(def.health || 20);" +
			"    var nbt = '{CustomName:\\'{\"text\":\"' + safeName + '\"}\\',CustomNameVisible:1b,Tags:[\"EaglerModEntity:' + id + '\"],Health:' + hp + 'f,Attributes:[{Name:\"generic.maxHealth\",Base:' + hp + '}]}';" +
			"    sendChat('/summon ' + base + ' ' + sx + ' ' + sy + ' ' + sz + ' ' + nbt);" +
			"  }" +
			"};" +
			"window.registerMod = function(mod) {" +
			"  if (!mod || typeof mod !== 'object') return;" +
			"  window.__eaglerModsList.push(mod);" +
			"  if (typeof mod.onEnable === 'function') { try { mod.onEnable(); } catch(e) { console.error('[Mod onEnable]', e); } }" +
			"};" +
			"window.__eaglerResetMods = function() {" +
			"  var list = window.__eaglerModsList || [];" +
			"  for (var i = 0; i < list.length; i++) {" +
			"    if (typeof list[i].onDisable === 'function') { try { list[i].onDisable(); } catch(e) { console.error('[Mod onDisable]', e); } }" +
			"  }" +
			"  window.__eaglerModsList = [];" +
			"  window.__eaglerModListeners = {};" +
			"  window.__eaglerCustomItems = {};" +
			"  window.__eaglerCustomBlocks = {};" +
			"  window.__eaglerCustomEntities = {};" +
			"};" +
			"window.__eaglerDispatchModEvent = function(ev, a, b, c) {" +
			"  var list = window.__eaglerModsList || [];" +
			"  for (var i = 0; i < list.length; i++) {" +
			"    var fn = list[i][ev];" +
			"    if (typeof fn === 'function') { try { fn.call(list[i], a, b, c); } catch(e) { console.error('[Mod ' + ev + ']', e); } }" +
			"  }" +
			"  var lns = (window.__eaglerModListeners && window.__eaglerModListeners[ev]) || [];" +
			"  for (var j = 0; j < lns.length; j++) {" +
			"    try { lns[j](a, b, c); } catch(e) { console.error('[Mod listener ' + ev + ']', e); } }" +
			"};" +
			"window.__eaglerDispatchModStringEvent = function(ev, str) {" +
			"  var list = window.__eaglerModsList || [];" +
			"  for (var i = 0; i < list.length; i++) {" +
			"    var fn = list[i][ev];" +
			"    if (typeof fn === 'function') { try { fn.call(list[i], str); } catch(e) { console.error('[Mod ' + ev + ']', e); } }" +
			"  }" +
			"  var lns = (window.__eaglerModListeners && window.__eaglerModListeners[ev]) || [];" +
			"  for (var j = 0; j < lns.length; j++) {" +
			"    try { lns[j](str); } catch(e) { console.error('[Mod listener ' + ev + ']', e); } }" +
			"};")
	public static native void initModBridge(ModDrawStringFn drawStr, ModDrawRectFn drawRect, ModChatFn chat, ModChatFn sendChat,
			ModGetNumberFn getFPS, ModGetNumberFn getX, ModGetNumberFn getY, ModGetNumberFn getZ,
			ModGetNumberFn getYaw, ModGetNumberFn getPitch, ModGetStringFn getPlayerName, ModGetNumberFn isInWorld,
			ModEngineActionFn engineAct, ModEngineQueryFn engineQry);

	@JSBody(params = {}, script = "if (window.__eaglerResetMods) { window.__eaglerResetMods(); }")
	public static native void resetModsJS();

	@JSBody(params = { "code" }, script = "try { (0, eval)(code); return ''; } catch(e) { return String(e && e.message ? e.message : e); }")
	public static native String evalModScript(String code);

	@JSBody(params = { "ev", "a", "b", "c" }, script = "if (window.__eaglerDispatchModEvent) { window.__eaglerDispatchModEvent(ev, a, b, c); }")
	public static native void dispatchModEvent(String ev, double a, double b, double c);

	@JSBody(params = { "ev", "str" }, script = "if (window.__eaglerDispatchModStringEvent) { window.__eaglerDispatchModStringEvent(ev, str); }")
	public static native void dispatchModStringEvent(String ev, String str);
}