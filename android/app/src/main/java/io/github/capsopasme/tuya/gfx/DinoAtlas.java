package io.github.capsopasme.tuya.gfx;

/**
 * 小霸王龙精灵图集的帧表和动画轨道（由 tools/dino_atlas/build_atlas.py 生成，请不要手改）。
 * 图集：res/drawable-nodpi/dino_sprites.webp，所有帧朝右，下面的坐标单位都是图集像素，除以 UNIT 才是游戏单位。
 * 原点 (OX, OY) = 肚皮正中的水平位置、脚底的高度（腾空的帧脚底是抬着的，OY 比图下沿更低）；
 * 座位 (SEAT_X, SEAT_Y) = 主角脚底原点相对恐龙原点的位置（游戏单位，X 朝后为负，Y 向上为正）。
 * 轨道 TR_xxx = 一串帧（关键帧 + 补帧，顺序播放），TRK_xxx = 其中每个关键帧在轨道里的下标。
 * 关键帧是手绘的，名字里带 _ 的是在两个关键帧之间自动补出来的过渡帧。
 */
final class DinoAtlas {
    private DinoAtlas() {
    }

    static final int W = 1536, H = 2600;
    /** 图集像素 / 游戏单位 */
    static final float UNIT = 3.8788f;
    static final int COUNT = 59;
    // 帧序号
    static final int J03 = 0;
    static final int J04 = 1;
    static final int J05 = 2;
    static final int J06 = 3;
    static final int J07 = 4;
    static final int J08 = 5;
    static final int J09 = 6;
    static final int J10 = 7;
    static final int H1 = 8;
    static final int H2 = 9;
    static final int H3 = 10;
    static final int L2 = 11;
    static final int L3 = 12;
    static final int L4 = 13;
    static final int W1 = 14;
    static final int W2 = 15;
    static final int W3 = 16;
    static final int W4 = 17;
    static final int R1 = 18;
    static final int R2 = 19;
    static final int R3 = 20;
    static final int S1 = 21;
    static final int S2 = 22;
    static final int S3 = 23;
    static final int S4 = 24;
    static final int S5 = 25;
    static final int J10_L2_1 = 26;
    static final int J10_L2_2 = 27;
    static final int L2_L3_1 = 28;
    static final int L2_L3_2 = 29;
    static final int L3_L4_1 = 30;
    static final int L3_L4_2 = 31;
    static final int L4_J03_1 = 32;
    static final int L4_J03_2 = 33;
    static final int J03_J04_1 = 34;
    static final int J04_J05_1 = 35;
    static final int J05_J06_1 = 36;
    static final int J06_J07_1 = 37;
    static final int J07_J08_1 = 38;
    static final int J08_J09_1 = 39;
    static final int J09_J10_1 = 40;
    static final int J05_H1_1 = 41;
    static final int H1_H3_1 = 42;
    static final int H3_H2_1 = 43;
    static final int H2_J09_1 = 44;
    static final int S1_S2_1 = 45;
    static final int S1_S2_2 = 46;
    static final int S2_S3_1 = 47;
    static final int S2_S3_2 = 48;
    static final int S3_S4_1 = 49;
    static final int S4_S5_1 = 50;
    static final int S5_S3_1 = 51;
    static final int W1_W2_1 = 52;
    static final int W2_W3_1 = 53;
    static final int W3_W4_1 = 54;
    static final int W3_R1_1 = 55;
    static final int R1_R2_1 = 56;
    static final int R2_R3_1 = 57;
    static final int R3_R1_1 = 58;

    static final String[] NAME = {"J03", "J04", "J05", "J06", "J07", "J08", "J09", "J10", "H1", "H2", "H3", "L2", "L3", "L4", "W1", "W2", "W3", "W4", "R1", "R2", "R3", "S1", "S2", "S3", "S4", "S5", "J10_L2_1", "J10_L2_2", "L2_L3_1", "L2_L3_2", "L3_L4_1", "L3_L4_2", "L4_J03_1", "L4_J03_2", "J03_J04_1", "J04_J05_1", "J05_J06_1", "J06_J07_1", "J07_J08_1", "J08_J09_1", "J09_J10_1", "J05_H1_1", "H1_H3_1", "H3_H2_1", "H2_J09_1", "S1_S2_1", "S1_S2_2", "S2_S3_1", "S2_S3_2", "S3_S4_1", "S4_S5_1", "S5_S3_1", "W1_W2_1", "W2_W3_1", "W3_W4_1", "W3_R1_1", "R1_R2_1", "R2_R3_1", "R3_R1_1"};
    static final short[] X = {692, 247, 1277, 257, 241, 697, 494, 1257, 478, 735, 244, 728, 948, 460, 258, 497, 744, 993, 481, 742, 242, 0, 0, 735, 750, 1000, 768, 0, 993, 1219, 230, 1142, 228, 0, 914, 976, 264, 0, 1259, 499, 506, 1241, 486, 0, 1216, 0, 1000, 465, 757, 251, 1000, 1240, 977, 1224, 0, 0, 1019, 508, 0};
    static final short[] Y = {0, 830, 1097, 1864, 1611, 2362, 1864, 1357, 830, 288, 288, 830, 2362, 0, 561, 561, 561, 561, 1611, 1864, 2115, 1357, 2362, 1611, 2115, 1864, 1097, 1097, 1611, 2115, 2362, 0, 0, 0, 0, 830, 1357, 1611, 1864, 2115, 1357, 561, 288, 288, 830, 2115, 2115, 2362, 1357, 1097, 1357, 1611, 288, 288, 561, 830, 1097, 1097, 1864};
    static final short[] FW = {220, 229, 239, 235, 238, 249, 246, 247, 248, 240, 240, 246, 236, 230, 237, 245, 247, 246, 252, 256, 255, 262, 228, 256, 248, 257, 249, 249, 245, 239, 233, 234, 230, 226, 226, 238, 240, 239, 246, 249, 249, 246, 247, 242, 244, 240, 217, 230, 241, 255, 255, 259, 245, 248, 256, 245, 256, 258, 255};
    static final short[] FH = {279, 264, 254, 248, 250, 233, 248, 251, 264, 268, 270, 260, 221, 281, 266, 266, 266, 266, 250, 246, 244, 252, 234, 250, 242, 245, 255, 258, 250, 238, 234, 272, 283, 286, 275, 260, 252, 251, 245, 243, 252, 265, 269, 271, 260, 245, 240, 234, 252, 258, 252, 249, 268, 268, 267, 265, 255, 256, 249};
    static final float[] OX = {169.7f, 175.3f, 174.0f, 170.4f, 174.4f, 178.5f, 174.9f, 171.4f, 171.2f, 172.0f, 179.7f, 191.2f, 179.3f, 170.9f, 177.0f, 183.6f, 185.4f, 192.2f, 169.5f, 168.5f, 169.6f, 183.2f, 142.6f, 170.7f, 169.7f, 172.3f, 179.2f, 186.2f, 190.2f, 184.2f, 178.3f, 176.3f, 171.9f, 171.9f, 173.3f, 177.3f, 174.0f, 173.4f, 177.5f, 177.5f, 174.9f, 174.0f, 176.7f, 176.7f, 173.9f, 172.2f, 154.2f, 147.7f, 160.7f, 171.7f, 172.3f, 172.3f, 180.6f, 185.4f, 190.2f, 177.4f, 169.5f, 169.6f, 170.6f};
    static final float[] OY = {278.0f, 262.0f, 253.0f, 248.9f, 249.0f, 240.2f, 247.0f, 250.0f, 265.4f, 267.0f, 268.0f, 258.0f, 220.0f, 280.0f, 265.0f, 265.0f, 265.0f, 264.0f, 249.0f, 257.0f, 254.6f, 250.0f, 233.0f, 257.3f, 252.8f, 257.0f, 254.0f, 257.0f, 247.0f, 235.0f, 242.0f, 261.0f, 282.0f, 277.0f, 275.0f, 259.0f, 252.0f, 250.0f, 246.0f, 245.0f, 250.0f, 260.4f, 268.0f, 269.0f, 258.0f, 245.0f, 240.0f, 241.3f, 249.3f, 256.3f, 256.0f, 258.3f, 266.0f, 266.0f, 265.0f, 257.0f, 254.0f, 257.0f, 252.6f};
    static final float[] SEAT_X = {-22.46f, -20.80f, -17.37f, -15.42f, -15.93f, -13.88f, -13.99f, -12.59f, -15.89f, -14.27f, -16.52f, -22.32f, -22.09f, -20.96f, -21.25f, -22.96f, -23.40f, -22.84f, -14.15f, -12.60f, -12.90f, -37.01f, -9.53f, -15.23f, -14.71f, -14.87f, -15.83f, -19.08f, -22.24f, -22.16f, -21.71f, -21.33f, -21.46f, -21.96f, -21.63f, -19.08f, -16.39f, -15.68f, -14.91f, -13.94f, -13.29f, -16.63f, -16.20f, -15.40f, -14.13f, -27.85f, -18.69f, -11.43f, -13.33f, -14.97f, -14.79f, -15.05f, -22.10f, -23.18f, -23.12f, -18.77f, -13.38f, -12.75f, -13.53f};
    static final float[] SEAT_Y = {23.93f, 19.11f, 21.55f, 24.44f, 24.68f, 25.44f, 26.75f, 28.07f, 22.54f, 23.52f, 21.56f, 18.27f, 15.87f, 26.77f, 19.46f, 19.49f, 19.49f, 19.27f, 21.06f, 23.78f, 23.88f, 9.78f, 26.07f, 20.80f, 21.26f, 20.60f, 24.80f, 21.54f, 17.47f, 16.67f, 19.50f, 23.13f, 25.82f, 24.88f, 21.52f, 20.33f, 23.00f, 24.56f, 25.06f, 26.09f, 27.41f, 22.05f, 22.05f, 22.54f, 25.13f, 15.21f, 20.64f, 24.32f, 22.56f, 21.03f, 20.93f, 20.70f, 19.48f, 19.49f, 19.38f, 20.27f, 22.42f, 23.83f, 22.47f};

    // 动画轨道
    static final int[] TR_LAUNCH = {J10, J10_L2_1, J10_L2_2, L2, L2_L3_1, L2_L3_2, L3, L3_L4_1, L3_L4_2, L4, L4_J03_1, L4_J03_2, J03};
    static final int[] TRK_LAUNCH = {0, 3, 6, 9, 12};
    static final int[] TR_AIR = {J03, J03_J04_1, J04, J04_J05_1, J05, J05_J06_1, J06, J06_J07_1, J07, J07_J08_1, J08, J08_J09_1, J09, J09_J10_1, J10};
    static final int[] TRK_AIR = {0, 2, 4, 6, 8, 10, 12, 14};
    static final int[] TR_AIRH = {J03, J03_J04_1, J04, J04_J05_1, J05, J05_H1_1, H1, H1_H3_1, H3, H3_H2_1, H2, H2_J09_1, J09, J09_J10_1, J10};
    static final int[] TRK_AIRH = {0, 2, 4, 6, 8, 10, 12, 14};
    static final int[] TR_FLUT = {J10, J09_J10_1, J09};
    static final int[] TRK_FLUT = {0, 2};
    static final int[] TR_SCARED = {S1, S1_S2_1, S1_S2_2, S2, S2_S3_1, S2_S3_2, S3, S3_S4_1, S4, S4_S5_1, S5, S5_S3_1, S3};
    static final int[] TRK_SCARED = {0, 3, 6, 8, 10, 12};
    static final int[] TR_WAVE = {W1, W1_W2_1, W2, W2_W3_1, W3, W3_W4_1, W4, W3_W4_1, W3, W2_W3_1, W2};
    static final int[] TRK_WAVE = {0, 2, 4, 6, 8, 10};
    static final int[] TR_LINK = {W3, W3_R1_1, R1};
    static final int[] TRK_LINK = {0, 2};
    static final int[] TR_RUN = {R1, R1_R2_1, R2, R2_R3_1, R3, R3_R1_1, R1};
    static final int[] TRK_RUN = {0, 2, 4, 6};
}
