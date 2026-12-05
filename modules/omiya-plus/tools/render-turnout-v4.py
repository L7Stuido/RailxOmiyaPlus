"""Render exported production geometry rehearsals; no browser or sandbox RPC required."""
from pathlib import Path
import json
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.collections import PolyCollection
from matplotlib.font_manager import FontProperties

module = Path(__file__).resolve().parents[1]
data = module / "build/geometry-v4"
output = module.parents[1] / "docs/research"
font = FontProperties(fname="C:/Windows/Fonts/msyh.ttc")
plt.rcParams.update({"font.family": font.get_name(), "axes.unicode_minus": False})
bg = "#f5f7fa"

def draw(ax, name, title, xlim, ylim):
    item = json.loads((data / (name + ".json")).read_text())
    rails = []
    for line in item["rails"]:
        p = np.array(line)[:, [0, 2]]
        for a, b in zip(p[:-1], p[1:]):
            d = b - a
            norm = np.linalg.norm(d)
            if norm < 1e-8:
                continue
            n = np.array([-d[1], d[0]]) / norm * .096
            rails.append([a+n, b+n, b-n, a-n])
    ax.set_facecolor(bg)
    ax.add_collection(PolyCollection(rails, facecolors="#687789", edgecolors="none", rasterized=True))
    ax.add_collection(PolyCollection([np.array(p)[:, [0, 2]] for p in item["channels"]], facecolors=bg, edgecolors="none", rasterized=True))
    ax.add_collection(PolyCollection([np.array(p)[:, [0, 2]] for p in item["footprints"]], facecolors="#008d9c", edgecolors="none", rasterized=True))
    for line in item["guards"]:
        if line["attached"]:
            p = line["points"][0]
            ax.plot(p[0], p[2], "o", ms=3, color="#ee8133")
    ax.set(xlim=xlim, ylim=ylim, aspect="equal")
    ax.set_title(title, loc="left", pad=12, fontsize=12, fontweight="bold")
    ax.tick_params(labelsize=8, colors="#617184")
    ax.set_xlabel("X / m", fontsize=9)
    ax.set_ylabel("Z / m", fontsize=9)
    for s in ax.spines.values():
        s.set_color("#d6dfe8")

fig, axs = plt.subplots(3, 2, figsize=(15, 12), layout="constrained")
draw(axs[0,0], "turnout", "01  内侧翼轨接回固定轨；外侧保持独立", (24.5, 39), (-1.6, 3.8))
draw(axs[0,1], "double-ended-crossing", "02  双端重复轨段：中心只生成一组菱形", (-6, 6), (-3, 3))
draw(axs[1,0], "three-way-crossing", "03  第三条轨穿过中心：优先保留轮缘槽", (-4, 4), (-3.4, 3.4))
draw(axs[1,1], "separated-crossings", "04  同路径远处护轨不会跨区连接", (-25, 15), (-7, 7))
draw(axs[2,0], "parallel-turnouts", "05  相邻两组道岔：各自连接与避让", (24, 40), (-1.5, 10))
draw(axs[2,1], "eight-track-yard", "06  8 轨 / 64 处钢轨交点：先开槽，再放护轨", (-24, 24), (-15, 15))
fig.suptitle("OmiyaPlus astra0925.4 · 复杂轨道几何预演", fontsize=20, fontweight="bold")
fig.supxlabel("灰：原钢轨占地   青：护轨/翼轨实际扫掠边界   橙点：接回固定轨   留白：轮缘通道\n基于自动测试导出的几何；非游戏截图，未包含枕木、光照和实际列车运行", fontsize=11, color="#415467")
output.mkdir(parents=True, exist_ok=True)
fig.savefig(output / "turnout-v4-rehearsal.png", dpi=145)
fig.savefig(output / "turnout-v4-rehearsal.pdf")
print(output / "turnout-v4-rehearsal.png")
