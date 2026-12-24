#!/system/bin/sh
# 真机测速（要 root）：su -c 'sh /sdcard/perf.sh'
#   同样整包编译、场景定死在同一幅画面、一场一场交替着跑，慢慢发热对两边一样。
#   帧率和各阶段耗时由游戏自己记（系统逐帧回报），不再用 gfxinfo 的总数。
#   毫秒会跟着降频变大，所以另外给“每帧用掉多少百万个时钟周期”（M周期）：它和频率无关，最能说明活有多重。
A=${A:-io.github.capsopasme.tuya}
B=${B:-}  # 另一个包名（改前 / 改后各装一个包名不同的版本）；不填就只测 A
OUT=${OUT:-/sdcard/perf.txt}
SCENES=${SCENES:-"live swamp desert vista-swamp vista-sakura gaze-sea dragon2 blood2 ult boss-rage kill-blood theme"}
PROF=${PROF:-"blood2 dragon2 swamp"}
WARM=${WARM:-5}
SECS=${SECS:-6}
G=${G:-/sys/class/kgsl/kgsl-3d0}
PROC=${PROC:-/proc}
DATA=${DATA:-/data/data}
T=${T:-/data/local/tmp/tuya_bench}
ACT=io.github.capsopasme.tuya.app.MainActivity
SP=${SP:-$(command -v simpleperf 2>/dev/null)}

say() { echo "$*" | tee -a "$OUT"; }
temp() { dumpsys battery | awk '/temperature:/ { printf "%.1f", $2 / 10 }'; }
up() { awk '{ print $1 }' $PROC/uptime; }
tid() { for d in $PROC/$1/task/*; do case "$(cat $d/comm 2>/dev/null)" in $2*) echo "${d##*/}"; return ;; esac; done; }
# 每条线程用掉的 CPU（单位 10 毫秒）：主线程 渲染线程 蒙版线程 其他
cpu() {
  for d in $PROC/$1/task/*; do
    c=$(cat $d/comm 2>/dev/null) || continue
    s=$(sed 's/.*) //' $d/stat 2>/dev/null) || continue
    echo "${d##*/} $1 $(echo "$c" | tr ' ' '_') $s"
  done | awk '{ v = $15 + $16; if ($1 == $2) m += v; else if ($3 ~ /^RenderThread/) r += v; else if ($3 ~ /^hwuiTask/) h += v; else o += v } END { print m + 0, r + 0, h + 0, o + 0 }'
}
cyc() { [ -n "$SP" ] && [ -n "$1" ] && $SP stat -t "$1" -e cpu-cycles --duration $SECS 2>/dev/null | tr -d ',' | awk '/cpu-cycles/ { print $1; exit }' > "$2"; }

one() { # 包 场景 标签
  for q in $A $B; do am force-stop $q; done
  win=$SECS; [ "$2" = live ] && win=$((SECS * 3))
  am start -n $1/$ACT --es scene "$2" --ei win $win > /dev/null 2>&1
  sleep $WARM
  p=$(pidof $1)
  if [ -z "$p" ]; then say "$2 $3 没跑起来"; return; fi
  : > $T.gpu; echo 0 > $T.c1; echo 0 > $T.c2
  c0=$(cpu $p); u0=$(up)
  cyc "$p" $T.c1 & k1=$!
  cyc "$(tid $p RenderThread)" $T.c2 & k2=$!
  n=0
  while [ $n -lt $((win * 2)) ]; do
    echo "$(cat $G/gpu_busy_percentage 2>/dev/null | tr -dc '0-9 ') $(cat $G/gpuclk 2>/dev/null)" >> $T.gpu
    sleep 0.5; n=$((n + 1))
  done
  c1=$(cpu $p); u1=$(up); lab=$(cat $DATA/$1/files/frames.txt 2>/dev/null)
  wait $k1 $k2 2>/dev/null
  awk -v s="$2" -v tag="$3" -v c0="$c0" -v c1="$c1" -v dt="$u0 $u1" -v lab="$lab" -v t="$(temp)" -v m1="$(cat $T.c1)" -v m2="$(cat $T.c2)" -v secs="$SECS" '
    $2 > 0 { g++; busy += $1; clk += $2 / 1e6; load += $1 / 100 * $2 / 1e6 }
    END {
      split(dt, u, " "); d = u[2] - u[1]; split(c0, x, " "); split(c1, y, " "); split(lab, L, " ")
      fps = L[1] + 0; f = fps; if (f < 1) f = 1; if (!g) g = 1; if (d <= 0) d = 1
      printf("%s\t%s\t%.0f\t%.2f\t%.0f\t%.0f\t%.2f\t%.2f\t%.2f\t%.2f\t%.0f\t%.0f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%.2f\t%s\n", s, tag, fps, load / g / f, clk / g, busy / g, m1 / secs / f / 1e6, m2 / secs / f / 1e6,
        (y[1] - x[1]) * 10 / d / f, (y[2] - x[2]) * 10 / d / f, (y[3] - x[3]) / d, (y[4] - x[4]) / d, L[5], L[7], L[9], L[11], L[13], L[16], t)
    }' $T.gpu | tee -a "$OUT"
}

prof() { # 包 场景：渲染线程、蒙版线程的时间都花在哪些函数上
  [ -n "$SP" ] || return
  for q in $A $B; do am force-stop $q; done
  am start -n $1/$ACT --es scene "$2" > /dev/null 2>&1
  sleep $WARM; p=$(pidof $1); [ -n "$p" ] || return
  $SP record -p $p -e cpu-cycles -f 2000 --duration 4 -o $T.data > /dev/null 2>&1
  { echo; echo "== $2 $3 各线程占比"; $SP report -i $T.data --sort comm 2>/dev/null | grep '%' | head -12
    echo "-- 渲染线程"; $SP report -i $T.data --comms RenderThread --sort dso,symbol 2>/dev/null | grep '%' | cut -c1-150 | head -45
    echo "-- 蒙版线程"; $SP report -i $T.data --comms hwuiTask0,hwuiTask1 --sort dso,symbol 2>/dev/null | grep '%' | cut -c1-150 | head -12; } >> "$OUT"
  echo "$2 $3 采样完"
}

[ "$(id -u)" = 0 ] || { echo "要用 su -c 运行"; exit 1; }
: > "$OUT"
for p in $A $B; do pm path $p > /dev/null 2>&1 || { say "没装 $p"; exit 1; }; done
say "$(getprop ro.product.model) $(getprop ro.build.version.incremental) $(date '+%m-%d %H:%M') 电池 $(temp)度 $(dumpsys battery | grep -cE 'powered: true') 路充电 simpleperf=${SP:-无}"
say "显卡频率上限：现在 $(( $(cat $G/max_gpuclk 2>/dev/null || echo 0) / 1000000 )) MHz，硬件最高 $(cat $G/gpu_available_frequencies 2>/dev/null | tr ' ' '\n' | sort -n | tail -1 | sed 's/000000$//') MHz"
echo "准备：整包编译、等音效合成完（一个包一分钟左右）"
for p in $A $B; do
  am force-stop $p
  case $p in *.tuya.a | *.tuya.perf) pm clear $p > /dev/null ;; esac # 只清测试包；正式版里有存档，不能动
  cmd package compile -m speed -f $p > /dev/null 2>&1
  am start -n $p/$ACT > /dev/null 2>&1
  n=0
  while [ $n -lt 90 ]; do
    w=$(ls $DATA/$p/cache/sfx*/*.wav 2>/dev/null | wc -l)
    [ "$w" -ge 116 ] && break
    sleep 1; n=$((n + 1))
  done
  am force-stop $p
  say "$p v$(dumpsys package $p | grep -oE 'versionCode=[0-9]+' | head -1) 编译 $(dumpsys package $p | grep -oE 'status=[a-z-]+' | head -1) 音效 $w 段 ${n}秒"
done
sleep 10
say "A = $A${B:+  B = $B}"
say "场景	版本	帧率	GPU M周期	GPU频率	GPU忙%	主线程M周期	渲染M周期	主线程ms	渲染ms	蒙版线程%	其他%	录制ms	同步ms	提交ms	换帧ms	GPUms	全程p95	温度"
i=0
for s in $SCENES; do
  i=$((i + 1))
  if [ -z "$B" ]; then one $A $s A; continue; fi
  if [ $((i % 2)) = 1 ]; then one $A $s A; one $B $s B; else one $B $s B; one $A $s A; fi
done
for s in $PROF; do prof $A $s A; [ -n "$B" ] && prof $B $s B; done
for q in $A $B; do am force-stop $q; done; rm -f $T.gpu $T.c1 $T.c2 $T.data
say "完成，结果在 $OUT"
