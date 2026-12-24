"""截取播放器真实窗口（用于验证迷你条 / 桌面组件外观）

注意：播放器进程是 DPI 不感知的，窗口坐标处在「逻辑像素」空间；
本脚本同样保持 DPI 不感知，再按系统缩放比换算成物理像素去抓屏。
"""
import ctypes
import sys
import time

from PIL import ImageGrab

u = ctypes.windll.user32
u.FindWindowW.restype = ctypes.c_void_p
u.FindWindowW.argtypes = [ctypes.c_wchar_p, ctypes.c_wchar_p]
u.SetForegroundWindow.argtypes = [ctypes.c_void_p]
u.GetWindowRect.argtypes = [ctypes.c_void_p, ctypes.c_void_p]
u.GetWindowRect.restype = ctypes.c_bool
u.GetDC.argtypes = [ctypes.c_void_p]
u.GetDC.restype = ctypes.c_void_p
u.ReleaseDC.argtypes = [ctypes.c_void_p, ctypes.c_void_p]

TITLE = sys.argv[1] if len(sys.argv) > 1 else 'musicdl · 音乐播放器'
out = sys.argv[2] if len(sys.argv) > 2 else r'assets\window-test.png'
show = len(sys.argv) > 3 and sys.argv[3] == 'show'

hwnd = u.FindWindowW(None, TITLE)
if not hwnd:
    print('no window:', TITLE)
    raise SystemExit(1)


class RECT(ctypes.Structure):
    _fields_ = [('l', ctypes.c_long), ('t', ctypes.c_long), ('r', ctypes.c_long), ('b', ctypes.c_long)]


hdc = u.GetDC(None)
ctypes.windll.gdi32.GetDeviceCaps.argtypes = [ctypes.c_void_p, ctypes.c_int]
ctypes.windll.gdi32.GetDeviceCaps.restype = ctypes.c_int
scale = ctypes.windll.gdi32.GetDeviceCaps(hdc, 88) / 96.0  # LOGPIXELSX
u.ReleaseDC(None, hdc)
if scale <= 0:
    scale = 1.0

r = RECT()
u.GetWindowRect(hwnd, ctypes.byref(r))
print('logical rect', r.l, r.t, r.r - r.l, r.b - r.t, 'scale', scale)
if show:
    u.SetForegroundWindow(hwnd)
    time.sleep(0.9)
bbox = (int(r.l * scale), int(r.t * scale), int(r.r * scale), int(r.b * scale))
img = ImageGrab.grab(bbox=bbox, all_screens=True)
img.save(out)
print('saved', out, img.size)
