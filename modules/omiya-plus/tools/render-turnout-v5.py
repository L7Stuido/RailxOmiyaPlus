"""Static inspection of exported production layout/PH geometry, without browser RPC."""
from pathlib import Path
import json
import numpy as np
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.collections import PolyCollection
from matplotlib.font_manager import FontProperties
from PIL import Image

module = Path(__file__).resolve().parents[1]
data = module / "build/geometry-v5"
output = module.parents[1] / "docs/research"
font = FontProperties(fname="C:/Windows/Fonts/msyh.ttc")
plt.rcParams.update({"font.family": font.get_name(), "axes.unicode_minus": False})

def top_faces(polygons):
    result = []
    for polygon in polygons:
        p = np.asarray(polygon)
        if len(p) < 3:
            continue
        if np.cross(p[1]-p[0], p[2]-p[0])[1] > 1e-9:
            result.append(p)
    return sorted(result, key=lambda p: p[:, 1].mean())

def draw(ax, name, title, xlim, ylim):
    item = json.loads((data / (name + "-preview.json")).read_text())
    ax.set_facecolor("#f0f3f5")
    sleepers = top_faces(item["sleepers"])
    ax.add_collection(PolyCollection([p[:, [0, 2]] for p in sleepers],
        facecolors=["#52605f" if p[:, 1].mean() > .128 else "#bdafa0" for p in sleepers], edgecolors="none", rasterized=True))
    ax.add_collection(PolyCollection([np.asarray(p)[:, [0, 2]] for p in item["running"]],
        facecolors="#637285", edgecolors="none", rasterized=True))
    ax.add_collection(PolyCollection([p[:, [0, 2]] for p in top_faces(item["guards"])],
        facecolors="#008d92", edgecolors="none", rasterized=True))
    network_name = "v5-L12.0S3.0Ytrue" if name == "short-symmetric" else "v5-" + name
    network = json.loads((module / "build/geometry-v4" / (network_name + ".json")).read_text())
    for line in network["guards"]:
        for attached, index in [(line["attached"], 0), (line["attachedEnd"], -1)]:
            if attached:
                p = line["points"][index]
                ax.plot(p[0], p[2], "o", ms=4, color="#e87522")
    ax.set(xlim=xlim, ylim=ylim, aspect="equal")
    ax.set_title(title, loc="left", fontsize=12, pad=12, fontweight="bold")
    ax.tick_params(labelsize=8, colors="#617184")
    ax.set_xlabel("X / m", fontsize=9)
    ax.set_ylabel("Z / m", fontsize=9)
    for spine in ax.spines.values():
        spine.set_color("#ced7df")

fig, ax = plt.subplots(3, 2, figsize=(16, 12), layout="constrained")
draw(ax[0, 0], "short-symmetric", "01  短对称岔：内翼轨接回固定跟端", (-.7, 13), (-5, 5))
draw(ax[0, 1], "short-symmetric", "02  回接细节：两条内翼轨连续；长枕沿主轴排布", (4, 8.5), (-2.5, 2.5))
draw(ax[1, 0], "diagonal-slip", "03  斜向复式交分：四端回接、中央菱形、统一长枕", (-26, 26), (-6.5, 6.5))
draw(ax[1, 1], "diagonal-slip", "04  交分中心：轮缘通道与连续护轨", (-8, 8), (-3.5, 3.5))
draw(ax[2, 0], "double-slip", "05  双交叉复合布局：同一岔区只保留一组枕木", (-26, 26), (-4.7, 4.7))
draw(ax[2, 1], "diagonal-slip", "06  PH 夹扣按钢轨位置及角度重排，尺寸不拉伸", (-18, -13), (-4.5, 4.5))
fig.suptitle("OmiyaPlus astra0925.5 · 内翼轨回接与岔区长枕预演", fontsize=20, fontweight="bold")
fig.supxlabel("灰：开槽后的钢轨占地  青：PH 护轨/翼轨顶面  棕：PH 长枕  深色：夹扣  橙点：回接点\n"
    "基于生产几何算法与 PH 模型导出；静态俯视预演，不含活动尖轨姿态、游戏贴图、光照或列车运行", fontsize=11, color="#415467")
output.mkdir(parents=True, exist_ok=True)
fig.savefig(output / "turnout-v5-rehearsal.png", dpi=150)
fig.savefig(output / "turnout-v5-rehearsal.pdf")
im = Image.open(output / "turnout-v5-rehearsal.png")
im.thumbnail((1800, 1400))
im.convert("RGB").save(output / "turnout-v5-rehearsal-view.jpg", quality=94)
print(output / "turnout-v5-rehearsal.png")
