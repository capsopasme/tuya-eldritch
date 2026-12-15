package io.github.capsopasme.tuya.gfx;

/**
 * 小霸王龙精灵图集的帧表（由 tools/dino_atlas/build_atlas.py 从切好的透明帧生成，请不要手改）。
 * 图集：res/drawable-nodpi/dino_sprites.webp，所有帧朝右，下面的坐标单位都是图集像素，除以 UNIT 才是游戏单位。
 * 原点 (OX, OY) = 肚皮正中的水平位置、脚底的高度（腾空的帧脚底是抬着的，OY 比图下沿更低）；
 * 座位 (SEAT_X, SEAT_Y) = 主角脚底原点相对恐龙原点的位置（游戏单位，X 朝后为负，Y 向上为正）。
 */
final class DinoAtlas {
    private DinoAtlas() {
    }

    static final int W = 1536, H = 1280;
    /** 图集像素 / 游戏单位 */
    static final float UNIT = 3.8788f;
    static final int COUNT = 28;
    // 帧序号
    static final int J01 = 0;
    static final int J02 = 1;
    static final int J03 = 2;
    static final int J04 = 3;
    static final int J05 = 4;
    static final int J06 = 5;
    static final int J07 = 6;
    static final int J08 = 7;
    static final int J09 = 8;
    static final int J10 = 9;
    static final int J11 = 10;
    static final int J12 = 11;
    static final int H1 = 12;
    static final int H2 = 13;
    static final int H3 = 14;
    static final int L3 = 15;
    static final int W1 = 16;
    static final int W2 = 17;
    static final int W3 = 18;
    static final int W4 = 19;
    static final int R1 = 20;
    static final int R2 = 21;
    static final int R3 = 22;
    static final int S1 = 23;
    static final int S2 = 24;
    static final int S3 = 25;
    static final int S4 = 26;
    static final int S5 = 27;

    static final String[] NAME = {"J01", "J02", "J03", "J04", "J05", "J06", "J07", "J08", "J09", "J10", "J11", "J12", "H1", "H2", "H3", "L3", "W1", "W2", "W3", "W4", "R1", "R2", "R3", "S1", "S2", "S3", "S4", "S5"};
    static final short[] X = {488, 0, 226, 497, 978, 1001, 249, 1254, 1238, 0, 742, 0, 728, 690, 448, 250, 932, 1171, 0, 249, 489, 0, 517, 1219, 1024, 743, 774, 258};
    static final short[] Y = {1057, 0, 0, 288, 288, 556, 556, 809, 556, 556, 1057, 1057, 288, 0, 0, 1057, 0, 0, 288, 288, 556, 809, 809, 288, 809, 556, 809, 809};
    static final short[] FW = {252, 224, 220, 229, 239, 235, 238, 249, 246, 247, 253, 248, 248, 240, 240, 236, 237, 245, 247, 246, 252, 256, 255, 262, 228, 256, 248, 257};
    static final short[] FH = {218, 286, 279, 264, 254, 248, 250, 233, 248, 251, 206, 221, 264, 268, 270, 221, 266, 266, 266, 266, 250, 246, 244, 252, 234, 250, 242, 245};
    static final float[] OX = {185.70f, 173.00f, 169.70f, 175.30f, 174.00f, 170.40f, 174.40f, 178.50f, 174.90f, 171.40f, 188.30f, 176.30f, 171.20f, 172.00f, 179.70f, 179.30f, 177.00f, 183.60f, 185.40f, 192.20f, 169.50f, 168.50f, 169.60f, 183.20f, 142.60f, 170.70f, 169.70f, 172.30f};
    static final float[] OY = {217.00f, 285.00f, 278.00f, 262.00f, 253.00f, 248.90f, 249.00f, 240.20f, 247.00f, 250.00f, 205.00f, 219.00f, 265.40f, 267.00f, 268.00f, 220.00f, 265.00f, 265.00f, 265.00f, 264.00f, 249.00f, 257.00f, 254.60f, 250.00f, 233.00f, 257.30f, 252.80f, 257.00f};
    static final float[] SEAT_X = {-17.30f, -22.78f, -22.46f, -20.80f, -17.37f, -15.42f, -15.93f, -13.88f, -13.99f, -12.59f, -17.19f, -15.92f, -15.89f, -14.27f, -16.52f, -22.09f, -21.25f, -22.96f, -23.40f, -22.84f, -14.15f, -12.60f, -12.90f, -37.01f, -9.53f, -15.23f, -14.71f, -14.87f};
    static final float[] SEAT_Y = {18.71f, 24.37f, 23.93f, 19.11f, 21.55f, 24.44f, 24.68f, 25.44f, 26.75f, 28.07f, 17.00f, 19.60f, 22.54f, 23.52f, 21.56f, 15.87f, 19.46f, 19.49f, 19.49f, 19.27f, 21.06f, 23.78f, 23.88f, 9.78f, 26.07f, 20.80f, 21.26f, 20.60f};
}
