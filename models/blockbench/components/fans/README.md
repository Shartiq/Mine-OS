# Mine-OS fan collection

![The five fan models](preview.png)

Open a .bbmodel directly in Blockbench. Each Generic Model includes a 128 × 128 palette texture and a separate Rotor group. Rotate that group about its local Z axis through (0, 6, 0). The chassis and motor support stay fixed. The front faces −Z. Each frame spans 12 model units, with mounting holes 10.5 units apart. The two premium designs use fixed RGB colors.

| Tier in Mine-OS | Design | Blades | Visual reference |
| --- | --- | ---: | --- |
| Budget | Frostik P12 | 5 | [ARCTIC P12 Pro LN](https://www.arctic.de/media/92/ca/e0/1771239441/Spec_Sheet_P12_Pro_LN_EN.pdf) |
| Standard | Hush Wings 3 | 7 | [be quiet! Pure Wings 3](https://www.bequiet.com/en-us/products/pure-wings-3-120mm-pwm) |
| Standard | Noctis N12 | 9 | [Noctua NF-A12x25](https://www.noctua.at/en/products/nf-a12x25-5v/specifications) |
| Premium | Lumi Li SL Arc | 7 | [Lian Li UNI FAN SL-INF](https://lian-li.com/product/uni-fan-sl-infinity/) |
| Premium | Cosair QL Pearl | 9 | [Corsair QL120 White](https://www.corsair.com/eu/en/p/case-fans/co-9050104-ww/icue-ql120-rgb-120mm-pwm-white-fan-triple-fan-kit-with-lighting-node-core-co-9050104-ww) |

These are original designs with fictional names and tiers. PC Assembly 2.0 supports optional fan upgrades alongside the built-in case fans. Running `node tools/fans.mjs` from the repository root regenerates the five source models and overwrites edits to those files.
