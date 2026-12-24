'''
musicdl 桌面版启动器
--------------------
把 Web 播放器塞进一个原生窗口（Edge WebView2），不弹浏览器、不带地址栏。
另外提供三套常驻形态：
  · 迷你播放器：独立无边框圆角小窗（带实时歌词行 + 置顶开关），进入时隐藏主窗口
  · 桌面歌词条：停靠在桌面底部、位于所有普通窗口之下的歌词条（Win+D 后自动回来）
  · 桌面组件：无边框透明小窗，常驻桌面置顶，可拖拽
既可以直接 python app_desktop.py 运行，也是 PyInstaller 打包的入口。
'''
import os
import sys
import time
import json
import socket
import ctypes
import threading
from ctypes import wintypes

import requests
from werkzeug.serving import make_server

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
if BASE_DIR not in sys.path:
    sys.path.insert(0, BASE_DIR)

# 打包成无控制台程序后 stdout/stderr 为 None，Flask/Werkzeug 打日志会崩
if sys.stdout is None:
    sys.stdout = open(os.devnull, 'w', encoding='utf-8')
if sys.stderr is None:
    sys.stderr = open(os.devnull, 'w', encoding='utf-8')

import app as webapp  # noqa: E402  (Flask 应用本体)


def free_port(start=5000, tries=40):
    for p in range(start, start + tries):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
            s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            try:
                s.bind(('127.0.0.1', p))
                return p
            except OSError:
                continue
    raise RuntimeError('找不到可用端口')


class ServerThread(threading.Thread):
    def __init__(self, port):
        super().__init__(daemon=True)
        self.port = port
        self.srv = make_server('127.0.0.1', port, webapp.app, threaded=True)

    def run(self):
        self.srv.serve_forever()

    def stop(self):
        try:
            self.srv.shutdown()
        except Exception:
            pass


# ---------------------------------------------------------------------------
# Win32 窗口工具（全部按 HWND 操作，坐标是物理像素；pywebview 启动时调用了 SetProcessDPIAware）
# ---------------------------------------------------------------------------
user32 = ctypes.windll.user32 if hasattr(ctypes, 'windll') else None


def _dbg(*args):
    if os.environ.get('SOUNDTRACK_DEBUG'):
        try:
            print('[dbg]', *args, file=sys.stderr, flush=True)
        except Exception:
            pass

HWND_TOPMOST = -1
HWND_NOTOPMOST = -2
HWND_BOTTOM = 1
SWP_NOSIZE = 0x0001
SWP_NOMOVE = 0x0002
SWP_NOZORDER = 0x0004
SWP_NOACTIVATE = 0x0010
SWP_FRAMECHANGED = 0x0020
SWP_SHOWWINDOW = 0x0040
GWL_STYLE = -16
GWL_EXSTYLE = -20
WS_CAPTION = 0x00C00000
WS_THICKFRAME = 0x00040000
WS_SYSMENU = 0x00080000
WS_MINIMIZEBOX = 0x00020000
WS_MAXIMIZEBOX = 0x00010000
WS_POPUP = 0x80000000
WS_EX_TOOLWINDOW = 0x00000080
WS_EX_APPWINDOW = 0x00040000
WS_EX_LAYERED = 0x00080000
WS_EX_TRANSPARENT = 0x00000020
WS_EX_NOACTIVATE = 0x08000000
SW_SHOWNOACTIVATE = 4
LWA_ALPHA = 0x00000002


def settings_path():
    '''用户级配置（桌面歌词位置 / 透明度），不随打包目录迁移丢失。'''
    base = os.environ.get('APPDATA')
    if base:
        return os.path.join(base, 'Soundtrack', 'settings.json')
    return os.path.join(BASE_DIR, '.soundtrack-settings.json')


def load_settings():
    try:
        with open(settings_path(), encoding='utf-8') as f:
            data = json.load(f)
        return data if isinstance(data, dict) else {}
    except Exception:
        return {}


def save_settings(data):
    path = settings_path()
    try:
        os.makedirs(os.path.dirname(path), exist_ok=True)
        tmp = path + '.tmp'
        with open(tmp, 'w', encoding='utf-8') as f:
            json.dump(data, f, ensure_ascii=False, indent=2)
        os.replace(tmp, path)
    except Exception:
        pass


def round_corners(hwnd, pref=2):
    '''Win11 原生圆角（2=ROUND，3=ROUNDSMALL）；旧系统忽略。'''
    try:
        dwm = ctypes.windll.dwmapi
        val = ctypes.c_int(pref)
        dwm.DwmSetWindowAttribute(ctypes.c_void_p(hwnd), ctypes.c_uint(33), ctypes.byref(val), ctypes.sizeof(val))
    except Exception:
        pass


def _init_win32():
    if not user32:
        return
    try:
        user32.FindWindowW.restype = ctypes.c_void_p
        user32.FindWindowW.argtypes = [ctypes.c_wchar_p, ctypes.c_wchar_p]
        user32.SetWindowPos.argtypes = [ctypes.c_void_p, ctypes.c_void_p] + [ctypes.c_int] * 4 + [ctypes.c_uint]
        user32.SetWindowPos.restype = ctypes.c_bool
        user32.GetWindowLongPtrW.restype = ctypes.c_ssize_t
        user32.GetWindowLongPtrW.argtypes = [ctypes.c_void_p, ctypes.c_int]
        user32.SetWindowLongPtrW.restype = ctypes.c_ssize_t
        user32.SetWindowLongPtrW.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_ssize_t]
        user32.GetWindowRect.argtypes = [ctypes.c_void_p, ctypes.POINTER(wintypes.RECT)]
        user32.GetWindowRect.restype = ctypes.c_bool
        user32.IsWindow.argtypes = [ctypes.c_void_p]
        user32.IsWindow.restype = ctypes.c_bool
        user32.IsWindowVisible.argtypes = [ctypes.c_void_p]
        user32.IsWindowVisible.restype = ctypes.c_bool
        user32.IsIconic.argtypes = [ctypes.c_void_p]
        user32.IsIconic.restype = ctypes.c_bool
        user32.ShowWindow.argtypes = [ctypes.c_void_p, ctypes.c_int]
        user32.GetCursorPos.argtypes = [ctypes.POINTER(wintypes.POINT)]
        user32.GetAsyncKeyState.argtypes = [ctypes.c_int]
        user32.GetAsyncKeyState.restype = ctypes.c_short
        user32.MonitorFromWindow.argtypes = [ctypes.c_void_p, wintypes.DWORD]
        user32.MonitorFromWindow.restype = ctypes.c_void_p
        user32.GetMonitorInfoW.argtypes = [ctypes.c_void_p, ctypes.c_void_p]
        user32.GetMonitorInfoW.restype = ctypes.c_bool
        user32.GetWindow.argtypes = [ctypes.c_void_p, ctypes.c_uint]
        user32.GetWindow.restype = ctypes.c_void_p
        user32.SetLayeredWindowAttributes.argtypes = [ctypes.c_void_p, ctypes.c_uint32, ctypes.c_ubyte, wintypes.DWORD]
        user32.SetLayeredWindowAttributes.restype = ctypes.c_bool
        if hasattr(user32, 'GetDpiForWindow'):
            user32.GetDpiForWindow.argtypes = [ctypes.c_void_p]
            user32.GetDpiForWindow.restype = ctypes.c_uint
        if hasattr(user32, 'GetDpiForSystem'):
            user32.GetDpiForSystem.restype = ctypes.c_uint
    except Exception:
        pass


_init_win32()


class _MONITORINFO(ctypes.Structure):
    _fields_ = [('cbSize', wintypes.DWORD), ('rcMonitor', wintypes.RECT),
                ('rcWork', wintypes.RECT), ('dwFlags', wintypes.DWORD)]


def rect_of(hwnd):
    r = wintypes.RECT()
    user32.GetWindowRect(hwnd, ctypes.byref(r))
    return r.left, r.top, r.right, r.bottom


def monitor_rects(hwnd=None):
    '''返回 (整屏矩形, 工作区矩形)，物理像素；hwnd 为空时取主显示器。'''
    try:
        MONITOR_DEFAULTTOPRIMARY = 1
        hmon = user32.MonitorFromWindow(hwnd, 2) if hwnd else user32.MonitorFromWindow(None, MONITOR_DEFAULTTOPRIMARY)
        mi = _MONITORINFO()
        mi.cbSize = ctypes.sizeof(_MONITORINFO)
        if user32.GetMonitorInfoW(hmon, ctypes.byref(mi)):
            m, w = mi.rcMonitor, mi.rcWork
            return (m.left, m.top, m.right, m.bottom), (w.left, w.top, w.right, w.bottom)
    except Exception:
        pass
    sw, sh = user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)
    return (0, 0, sw, sh), (0, 0, sw, sh - 64)


def dpi_scale(hwnd=None):
    try:
        if hwnd and hasattr(user32, 'GetDpiForWindow'):
            return max(1.0, user32.GetDpiForWindow(hwnd) / 96.0)
        if hasattr(user32, 'GetDpiForSystem'):
            return max(1.0, user32.GetDpiForSystem() / 96.0)
    except Exception:
        pass
    return 1.0


def screen_size():
    '''工作区（不含任务栏）尺寸，物理像素'''
    try:
        _, w = monitor_rects(None)
        return w[2] - w[0], w[3] - w[1]
    except Exception:
        return 1920, 1040


def place_hwnd(hwnd, x=None, y=None, w=None, h=None, topmost=None):
    '''设置位置/大小/置顶状态。topmost=True 置顶，False 取消置顶，None 不改 Z 序。'''
    try:
        flags = SWP_NOACTIVATE
        if x is None or y is None:
            flags |= SWP_NOMOVE
        if w is None or h is None:
            flags |= SWP_NOSIZE
        if topmost is True:
            after = ctypes.c_void_p(HWND_TOPMOST)
            flags |= SWP_SHOWWINDOW
        elif topmost is False:
            after = ctypes.c_void_p(HWND_NOTOPMOST)
        else:
            after = None
            flags |= SWP_NOZORDER
        return bool(user32.SetWindowPos(hwnd, after, int(x or 0), int(y or 0), int(w or 0), int(h or 0), flags))
    except Exception:
        return False


def set_frameless_hwnd(hwnd, frameless):
    '''隐藏 / 恢复原生标题栏'''
    try:
        style = user32.GetWindowLongPtrW(hwnd, GWL_STYLE)
        chrome = WS_CAPTION | WS_THICKFRAME | WS_SYSMENU | WS_MINIMIZEBOX | WS_MAXIMIZEBOX
        new = (style & ~chrome) if frameless else (style | chrome)
        if new != style:
            user32.SetWindowLongPtrW(hwnd, GWL_STYLE, new)
        user32.SetWindowPos(hwnd, None, 0, 0, 0, 0,
                            SWP_FRAMECHANGED | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE)
        return True
    except Exception:
        return False


def drag_hwnd(hwnd):
    '''拖动无边框窗口：跟随光标移动，直到松开左键'''
    try:
        r = rect_of(hwnd)
        pt = wintypes.POINT()
        user32.GetCursorPos(ctypes.byref(pt))
        dx, dy = pt.x - r[0], pt.y - r[1]
        w, h = r[2] - r[0], r[3] - r[1]
        while user32.GetAsyncKeyState(0x01) & 0x8000:  # 左键仍按下
            user32.GetCursorPos(ctypes.byref(pt))
            user32.SetWindowPos(hwnd, None, pt.x - dx, pt.y - dy, w, h, SWP_NOZORDER | SWP_NOACTIVATE)
            time.sleep(0.012)
        return True
    except Exception:
        return False


def window_handle(window):
    '''拿到 pywebview 窗口背后的 WinForms 顶层窗口句柄'''
    try:
        from webview.platforms import winforms as wf
        form = wf.BrowserView.instances.get(window.uid)
        if form is not None:
            return int(form.Handle.ToInt64())
    except Exception:
        pass
    return None


class WindowCtl:
    '''主窗口 / 迷你播放器 / 桌面歌词层 / 桌面组件的形态切换'''

    MAIN_TITLE = 'musicdl · 音乐播放器'
    MINI_TITLE = '声轨 · 迷你播放器'
    DESK_TITLE = '声轨 · 桌面歌词'
    MAIN_SIZE = (1320, 880)
    MINI_SIZE = (456, 152)      # 逻辑像素，乘 DPI 缩放后为物理尺寸
    DESK_SIZE = (880, 118)      # 桌面歌词条（停靠桌面、普通窗口之下）
    WIDGET_SIZE = (372, 124)
    EDGE_MARGIN = 18            # 迷你条距工作区边缘的逻辑像素
    DESK_MARGIN = 12            # 桌面歌词条距任务栏的逻辑像素

    def __init__(self, port):
        self.port = port
        self.main = None
        self.main_hwnd = None
        self.mini_win = None
        self.mini_hwnd = None
        self.widget = None
        self.desk_win = None
        self.desk_hwnd = None
        self.mini = False
        self.pinned = True
        self.fullscreen = False
        self._desk_stop = threading.Event()
        self._desk_dragging = threading.Event()
        saved = load_settings().get('desk')
        saved = saved if isinstance(saved, dict) else {}
        self.desk_pos = None
        try:
            self.desk_pos = [int(saved['x']), int(saved['y'])]
        except Exception:
            self.desk_pos = None
        try:
            self.desk_opacity = max(0.35, min(1.0, float(saved.get('opacity', 1.0))))
        except Exception:
            self.desk_opacity = 1.0
        self.desk_min_opacity = 0.35

    # ---------- 绑定 ----------
    def bind(self, win):
        self.main = win
        self._remember_hwnd(win, 'main_hwnd')

    def _remember_hwnd(self, win, attr):
        def remember(*_):
            h = window_handle(win)
            _dbg('remember_hwnd', attr, h)
            if h:
                setattr(self, attr, h)
        for name in ('shown', 'loaded'):
            try:
                ev = getattr(win.events, name)
                ev += remember
            except Exception:
                pass

    def _bg(self, fn):
        threading.Thread(target=fn, daemon=True).start()

    # ---------- 迷你播放器 ----------
    def to_mini(self):
        if self.mini:
            return {'mode': 'mini'}
        if self.fullscreen:
            self._set_fullscreen(False)
        self.mini = True
        self.pinned = True
        if self.mini_win is not None:
            return {'mode': 'mini'}
        if self.desk_win is not None:
            self.close_desk()
        self._bg(self._enter_mini)
        return {'mode': 'mini'}

    def _animate_main_leave(self):
        '''主窗口淡出：由页面里的 __desktopMode 钩子播放 160ms 退场过渡'''
        try:
            self.main.evaluate_js(
                "window.__desktopMode && window.__desktopMode('leave-mini')")
        except Exception:
            pass

    def _enter_mini(self):
        import webview
        if self.mini_win is not None or self.main is None:
            return
        scale = dpi_scale()
        _, (wl, wt, wr, wb) = monitor_rects(None)
        x0 = int(wr / scale) - self.MINI_SIZE[0] - self.EDGE_MARGIN
        y0 = int(wb / scale) - self.MINI_SIZE[1] - self.EDGE_MARGIN
        try:
            w = webview.create_window(
                self.MINI_TITLE,
                f'http://127.0.0.1:{self.port}/static/mini.html',
                width=self.MINI_SIZE[0], height=self.MINI_SIZE[1], x=max(0, x0), y=max(0, y0),
                frameless=True, transparent=False, background_color='#1b1613', on_top=True, resizable=False,
                easy_drag=False, focus=False, text_select=False,
            )
        except Exception:
            self.mini = False
            return
        self.mini_win = w
        self._remember_hwnd(w, 'mini_hwnd')
        entered = [False]

        def on_loaded(*_):
            if entered[0] or self.mini_win is not w or not self.mini:
                return
            entered[0] = True
            self._place_mini()
            # 先让主界面轻微收缩淡出，再把迷你条托出来，避免两扇窗硬切
            self._animate_main_leave()
            time.sleep(0.16)
            self._hide_main()
            webapp.publish_mode('mini')
            # 再校一次位置/圆角，等 DWM 与 WebView2 尺寸稳定
            time.sleep(0.45)
            self._place_mini()

        try:
            w.events.loaded += on_loaded
        except Exception:
            pass
        # 兜底：即使 loaded 事件没触发，也在页面起来后切到迷你条
        time.sleep(1.4)
        if self.mini_win is w:
            on_loaded()

    def _hide_main(self):
        try:
            self.main.hide()
        except Exception:
            pass

    def _place_mini(self):
        w = self.mini_win
        if w is None:
            return
        hwnd = self.mini_hwnd or window_handle(w)
        if not hwnd:
            return
        self.mini_hwnd = hwnd
        scale = dpi_scale(hwnd)
        ww, wh = int(round(self.MINI_SIZE[0] * scale)), int(round(self.MINI_SIZE[1] * scale))
        _, (wl, wt, wr, wb) = monitor_rects(None)
        margin = int(round(self.EDGE_MARGIN * scale))
        place_hwnd(hwnd, wr - ww - margin, wb - wh - margin, ww, wh, topmost=True)
        round_corners(hwnd, 2)

    def toggle_pin(self):
        '''迷你播放器置顶开关；返回 {'pinned': bool}'''
        self.pinned = not self.pinned
        hwnd = self.mini_hwnd or (window_handle(self.mini_win) if self.mini_win is not None else None)
        if hwnd:
            self.mini_hwnd = hwnd
            place_hwnd(hwnd, topmost=bool(self.pinned))
            if self.pinned:
                try:
                    user32.SetWindowPos(hwnd, ctypes.c_void_p(HWND_TOPMOST), 0, 0, 0, 0,
                                        SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE)
                except Exception:
                    pass
        return {'pinned': bool(self.pinned)}

    def drag(self):
        hwnd = self.mini_hwnd if self.mini else self.main_hwnd
        if hwnd:
            self._bg(lambda: drag_hwnd(hwnd))

    def to_normal(self):
        if self.fullscreen:
            self._set_fullscreen(False)
            return
        self.mini = False
        self._bg(self._leave_mini)

    def _leave_mini(self):
        w, self.mini_win = self.mini_win, None
        self.mini_hwnd = None
        if w is not None:
            try:
                w.destroy()
            except Exception:
                pass
        m = self.main
        if m is None:
            return
        try:
            m.show()
        except Exception:
            pass
        try:
            m.restore()
        except Exception:
            pass
        hwnd = self.main_hwnd or window_handle(m)
        if hwnd:
            self.main_hwnd = hwnd
            place_hwnd(hwnd, topmost=False)
            scale = dpi_scale(hwnd)
            _, (wl, wt, wr, wb) = monitor_rects(hwnd)
            avail_w, avail_h = wr - wl, wb - wt
            ww = min(int(self.MAIN_SIZE[0] * scale), avail_w - 40)
            wh = min(int(self.MAIN_SIZE[1] * scale), avail_h - 40)
            place_hwnd(hwnd, wl + (avail_w - ww) // 2, wt + (avail_h - wh) // 2, ww, wh, topmost=False)
        # 等窗口在屏幕上就位后再触发页面入场过渡
        time.sleep(0.08)
        webapp.publish_flag('fullscreen', False)
        webapp.publish_mode('normal')
        try:
            m.evaluate_js("window.__desktopMode && window.__desktopMode('enter-normal')")
        except Exception:
            pass

    # ---------- 最小化 / 全屏 ----------
    def minimize(self):
        '''最小化到任务栏（与迷你模式相互独立，由系统播放原生收起动画）'''
        if self.mini:
            return {'minimized': False}
        if self.main is not None:
            try:
                self.main.minimize()
            except Exception:
                return {'minimized': False}
        return {'minimized': True}

    def _set_fullscreen(self, target):
        if self.main is None or self.mini:
            return self.fullscreen
        target = bool(target)
        if target == self.fullscreen:
            return self.fullscreen
        try:
            self.main.toggle_fullscreen()
        except Exception:
            return self.fullscreen
        self.fullscreen = target
        webapp.publish_flag('fullscreen', target)
        return self.fullscreen

    def toggle_fullscreen(self):
        if self.mini:
            return {'fullscreen': False}
        return {'fullscreen': self._set_fullscreen(not self.fullscreen)}

    # ---------- 跨窗口播放指令 ----------
    def command(self, cmd):
        '''把迷你条/桌面歌词/组件发出的播放指令直接交给主窗口，隐藏时也不丢。'''
        if self.main is None:
            return False
        try:
            js = (
                "(function(){try{if(typeof window.__hubCommand==='function'){"
                f"window.__hubCommand({json.dumps(cmd)});return true;"
                "}}catch(e){}return false;})()"
            )
            return bool(self.main.evaluate_js(js))
        except Exception:
            return False

    # ---------- 桌面歌词层（壁纸式背景层） ----------
    def toggle_desk(self):
        if self.desk_win is not None:
            self.close_desk()
            return {'desk': False}
        self.open_desk()
        return {'desk': self.desk_win is not None}

    def open_desk(self):
        if self.desk_win is not None:
            return
        import webview
        scale = dpi_scale()
        _, (wl, wt, wr, wb) = monitor_rects(None)
        wlog, hlog = self.DESK_SIZE
        x0 = int((wl + wr) / 2 / scale - wlog / 2)
        y0 = int(wb / scale - hlog - self.DESK_MARGIN)
        try:
            w = webview.create_window(
                self.DESK_TITLE,
                f'http://127.0.0.1:{self.port}/static/desklyric.html',
                width=wlog, height=hlog, x=max(0, x0), y=max(0, y0),
                frameless=True, transparent=False, background_color='#17130f', on_top=False, resizable=False,
                easy_drag=False, focus=False, text_select=False,
            )
        except Exception:
            self.desk_win = None
            return
        self.desk_win = w
        self.desk_hwnd = None
        self._remember_hwnd(w, 'desk_hwnd')
        stop = threading.Event()
        self._desk_stop = stop
        threading.Thread(target=self._finish_desk_open, args=(w, stop), daemon=True).start()
        webapp.publish_flag('desk', True)
        webapp.publish_flag('desk_opacity', round(self.desk_opacity, 3))

    def _finish_desk_open(self, w, stop):
        '''等窗口建好后改成：停靠桌面底部居中、贴在普通窗口之下（桌面之上）、不抢焦点、不进任务栏/Alt+Tab。'''
        _dbg('finish_desk_open start')
        hwnd = None
        for _ in range(80):
            if stop.is_set() or self.desk_win is not w:
                _dbg('finish aborted in wait')
                return
            hwnd = self.desk_hwnd
            if hwnd:
                break
            time.sleep(0.1)
        _dbg('finish hwnd', hwnd)
        if not hwnd:
            return
        time.sleep(0.45)
        if stop.is_set() or self.desk_win is not w:
            return
        try:
            ex = user32.GetWindowLongPtrW(hwnd, GWL_EXSTYLE)
            ex = (ex | WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW | WS_EX_LAYERED) & ~WS_EX_APPWINDOW
            user32.SetWindowLongPtrW(hwnd, GWL_EXSTYLE, ex)
        except Exception:
            pass
        self._apply_desk_opacity(hwnd)
        round_corners(hwnd, 2)
        self._dock_desk(hwnd, framechanged=True)
        # 看门狗：Win+D / 显示桌面 后保持可见并始终贴在桌面正上方、所有普通窗口之下
        while not stop.is_set() and self.desk_win is w:
            time.sleep(0.7)
            if stop.is_set() or self.desk_win is not w:
                break
            try:
                if not user32.IsWindow(hwnd):
                    break
                if self._desk_dragging.is_set():
                    continue
                if user32.IsIconic(hwnd) or not user32.IsWindowVisible(hwnd):
                    user32.ShowWindow(hwnd, SW_SHOWNOACTIVATE)
                self._dock_desk(hwnd)
            except Exception:
                pass

    def _apply_desk_opacity(self, hwnd):
        '''把透明度作用到整个歌词条窗口（35%–100%）。'''
        try:
            ex = user32.GetWindowLongPtrW(hwnd, GWL_EXSTYLE)
            if not (ex & WS_EX_LAYERED):
                user32.SetWindowLongPtrW(hwnd, GWL_EXSTYLE, ex | WS_EX_LAYERED)
                user32.SetWindowPos(hwnd, None, 0, 0, 0, 0,
                                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_FRAMECHANGED)
            alpha = int(round(max(self.desk_min_opacity, min(1.0, self.desk_opacity)) * 255))
            return bool(user32.SetLayeredWindowAttributes(hwnd, 0, alpha, LWA_ALPHA))
        except Exception as e:
            _dbg('opacity err', repr(e))
            return False

    def _save_desk_settings(self):
        data = load_settings()
        desk = data.get('desk') if isinstance(data.get('desk'), dict) else {}
        if self.desk_pos:
            desk['x'], desk['y'] = int(self.desk_pos[0]), int(self.desk_pos[1])
        desk['opacity'] = round(float(self.desk_opacity), 3)
        data['desk'] = desk
        save_settings(data)

    def set_desk_opacity(self, data):
        '''设置歌词条透明度（0.35–1.0），立即生效并持久化。'''
        try:
            val = float((data or {}).get('opacity'))
        except Exception:
            return {'opacity': round(self.desk_opacity, 3)}
        self.desk_opacity = max(self.desk_min_opacity, min(1.0, val))
        hwnd = self.desk_hwnd or (window_handle(self.desk_win) if self.desk_win is not None else None)
        if hwnd:
            self.desk_hwnd = hwnd
            self._apply_desk_opacity(hwnd)
        self._save_desk_settings()
        webapp.publish_flag('desk_opacity', round(self.desk_opacity, 3))
        return {'opacity': round(self.desk_opacity, 3)}

    def desk_drag(self):
        '''按住歌词条空白处拖动；松手后保存位置。'''
        hwnd = self.desk_hwnd or (window_handle(self.desk_win) if self.desk_win is not None else None)
        if not hwnd or self._desk_dragging.is_set():
            return {'dragging': False}
        self.desk_hwnd = hwnd
        self._bg(lambda: self._desk_drag_loop(hwnd))
        return {'dragging': True}

    def _desk_drag_loop(self, hwnd):
        if self._desk_dragging.is_set():
            return
        self._desk_dragging.set()
        try:
            r = rect_of(hwnd)
            w, h = r[2] - r[0], r[3] - r[1]
            pt = wintypes.POINT()
            user32.GetCursorPos(ctypes.byref(pt))
            dx, dy = pt.x - r[0], pt.y - r[1]
            _, (wl, wt, wr, wb) = monitor_rects(hwnd)
            max_x, max_y = max(wl, wr - w), max(wt, wb - h)
            moved = False
            while user32.GetAsyncKeyState(0x01) & 0x8000:
                if self.desk_win is None or self._desk_stop.is_set():
                    break
                user32.GetCursorPos(ctypes.byref(pt))
                nx = min(max(pt.x - dx, wl), max_x)
                ny = min(max(pt.y - dy, wt), max_y)
                user32.SetWindowPos(hwnd, None, int(nx), int(ny), w, h, SWP_NOZORDER | SWP_NOACTIVATE)
                moved = True
                time.sleep(0.012)
            if moved and self.desk_win is not None:
                r = rect_of(hwnd)
                self.desk_pos = [int(r[0]), int(r[1])]
                self._save_desk_settings()
        except Exception as e:
            _dbg('desk drag err', repr(e))
        finally:
            self._desk_dragging.clear()

    def _dock_desk(self, hwnd, framechanged=False):
        '''把歌词条放到「桌面正上方、其余窗口之下」；用户拖过则保持自定义位置。

        Win+D 时桌面(Progman)会被提到 Z 序最前，此时上面没有窗口，就放到 HWND_TOP —— 桌面可见时它就露出来；
        平常 Progman 在最底，插入到它上面那个窗口的后面，等于桌面之上、所有普通窗口之下。
        '''
        if self._desk_dragging.is_set():
            return
        try:
            scale = dpi_scale(hwnd)
            ww, wh = int(round(self.DESK_SIZE[0] * scale)), int(round(self.DESK_SIZE[1] * scale))
            _, (wl, wt, wr, wb) = monitor_rects(hwnd)
            # 底边：可见任务栏贴着底边时让开它；自动隐藏任务栏被系统报告为全屏工作区，也预留一条高度免得弹出时盖住歌词条
            floor = wb
            try:
                tray = user32.FindWindowW('Shell_TrayWnd', None)
                tray_visible = False
                if tray and user32.IsWindowVisible(tray):
                    tr = rect_of(tray)
                    if (tr[3] - tr[1]) >= 16 and tr[1] >= wt:
                        floor = tr[1]
                        tray_visible = True
                if not tray_visible:
                    floor = min(floor, wb - int(round(56 * scale)))
            except Exception:
                pass
            if self.desk_pos:
                x = min(max(int(self.desk_pos[0]), wl), max(wl, wr - ww))
                y = min(max(int(self.desk_pos[1]), wt), max(wt, wb - wh))
            else:
                x = (wl + wr - ww) // 2
                y = floor - wh - int(round(self.DESK_MARGIN * scale))
            flags = SWP_NOACTIVATE | SWP_SHOWWINDOW
            if framechanged:
                flags |= SWP_FRAMECHANGED
            after = None
            try:
                prog = user32.FindWindowW('Progman', None)
                if prog:
                    above = user32.GetWindow(prog, 3)  # GW_HWNDPREV: window right above the desktop in Z order
                    if above == hwnd:
                        flags |= SWP_NOZORDER
                    elif above:
                        after = ctypes.c_void_p(above)
                    else:
                        after = ctypes.c_void_p(0)  # HWND_TOP: desktop is on top (Win+D), sit right above it
                else:
                    after = ctypes.c_void_p(HWND_BOTTOM)
            except Exception:
                after = ctypes.c_void_p(HWND_BOTTOM)
                flags |= 0
            if after is None and not (flags & SWP_NOZORDER):
                flags |= SWP_NOZORDER
            ok = user32.SetWindowPos(hwnd, after, x, y, ww, wh, flags)
            _dbg('dock', hex(hwnd), 'after', after, 'ok', bool(ok), 'target', (x, y, ww, wh))
        except Exception as e:
            _dbg('dock err', repr(e))

    def close_desk(self):
        try:
            self._desk_stop.set()
        except Exception:
            pass
        w, self.desk_win = self.desk_win, None
        self.desk_hwnd = None

        def job():
            if w is None:
                return
            try:
                # 先让歌词条内容淡出，再销毁窗口，避免整块硬切
                w.evaluate_js("window.__deskLeave && window.__deskLeave()")
                time.sleep(0.16)
            except Exception:
                pass
            try:
                w.destroy()
            except Exception:
                pass
        threading.Thread(target=job, daemon=True).start()
        webapp.publish_flag('desk', False)

    # ---------- 桌面组件 ----------
    def toggle_widget(self):
        if self.widget is not None:
            self.close_widget()
        else:
            self.open_widget()

    def open_widget(self):
        import webview
        sw, sh = screen_size()
        w, h = self.WIDGET_SIZE
        try:
            self.widget = webview.create_window(
                '声轨组件',
                f'http://127.0.0.1:{self.port}/static/widget.html',
                width=w, height=h,
                x=max(0, sw - w - 60), y=max(0, sh - h - 140),
                frameless=True, transparent=True, on_top=True,
                resizable=False, easy_drag=True, text_select=False,
            )
        except Exception:
            self.widget = None
            return
        webapp.publish_flag('widget', True)

    def close_widget(self):
        w, self.widget = self.widget, None

        def job():
            if w is None:
                return
            try:
                time.sleep(0.15)  # 让加载中的脚本先跑完，避免销毁瞬间报 WebView2 disposed
                w.destroy()
            except Exception:
                pass
        threading.Thread(target=job, daemon=True).start()
        webapp.publish_flag('widget', False)

    def close_all(self):
        self.close_widget()
        self.close_desk()
        w, self.mini_win = self.mini_win, None
        self.mini_hwnd = None
        if w is not None:
            try:
                w.destroy()
            except Exception:
                pass


def wait_ready(port, timeout=120):
    url = f'http://127.0.0.1:{port}/api/sources'
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            if requests.get(url, timeout=2).status_code == 200:
                return True
        except Exception:
            pass
        time.sleep(0.4)
    return False


def main():
    port = int(os.environ.get('PORT') or free_port())
    server = ServerThread(port)
    server.start()

    ctl = WindowCtl(port)

    def set_desk_opacity_request(data):
        return ctl.set_desk_opacity(data)
    set_desk_opacity_request.takes_json = True

    webapp.WINDOW_ACTIONS.update({
        'mini': ctl.to_mini,
        'normal': ctl.to_normal,
        'restore_main': ctl.to_normal,
        'minimize': ctl.minimize,
        'fullscreen': ctl.toggle_fullscreen,
        'command': ctl.command,
        'widget_toggle': ctl.toggle_widget,
        'close_widget': ctl.close_widget,
        'drag': ctl.drag,
        'mini_drag': ctl.drag,
        'mini_pin': ctl.toggle_pin,
        'desk_toggle': ctl.toggle_desk,
        'close_desk': ctl.close_desk,
        'desk_drag': ctl.desk_drag,
        'desk_opacity': set_desk_opacity_request,
    })

    import webview
    win = webview.create_window(
        WindowCtl.MAIN_TITLE,
        f'http://127.0.0.1:{port}',
        width=WindowCtl.MAIN_SIZE[0],
        height=WindowCtl.MAIN_SIZE[1],
        background_color='#12100f',
        text_select=True,
    )
    ctl.bind(win)

    try:
        webview.start(debug=False, private_mode=False)
    finally:
        ctl.close_all()
        server.stop()


if __name__ == '__main__':
    main()
