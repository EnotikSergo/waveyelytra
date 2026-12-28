package com.waveyelytra.elytra.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;

import com.waveyelytra.elytra.sim.ElytraChain;
import com.waveyelytra.elytra.sim.ElytraShape;
import com.waveyelytra.elytra.sim.WingSimulation;

public final class WingMeshBuilder {
	private static final int COLUMNS = 10;
	private static final int ROWS = 20;
	private static final int LAYERS = 2;
	private static final float UV_INSET = 0.3F;
	private static final int STRIDE = 9;

	private static float[] spine = new float[0];
	private static float[] frames = new float[0];
	private static final float[] rotation = new float[9];
	private static final float[] pivot = new float[3];
	private static float[] rotor = new float[0];

	private WingMeshBuilder() {
	}

	public static void build(WingSimulation sim, WingMask mask, float partialTick, float elytraRotX, float elytraRotY,
			float elytraRotZ, float crouch, float flap, float sweep, float extraLeft, float extraRight, float heli,
			float rigid, float scale, float thickness,
			PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
		float[][] templates = template(mask, sim.segments);
		for (int w = 0; w < 2; w++) {
			ElytraChain chain = sim.chains[w];
			float extra = chain.side > 0.0F ? extraLeft : extraRight;
			ElytraShape.rigidPose(chain.side, elytraRotX, elytraRotY, elytraRotZ, crouch, flap, sweep, extra, heli, rotation,
					pivot);
			buildFrames(chain, partialTick, rigid, scale);
			emit(templates[w], chain, scale, thickness, pose, buffer, light, overlay, color);
		}
	}

	private static void buildFrames(ElytraChain chain, float pt, float rigid, float scale) {
		int n = chain.points;
		if (spine.length < n * 3) {
			spine = new float[n * 3];
			frames = new float[n * 9];
			rotor = new float[n * 3];
		}
		for (int i = 0; i < n * 3; i++) {
			spine[i] = chain.tickPos[i] + (chain.pos[i] - chain.tickPos[i]) * pt;
		}
		if (rigid > 0.0F) {
			ElytraChain.spinePoints(chain.side, chain.segments, scale, rotation, pivot, rotor);
			for (int i = 0; i < n * 3; i++) {
				spine[i] += (rotor[i] - spine[i]) * rigid;
			}
		}
		float rx = rotation[0], ry = rotation[3], rz = rotation[6];
		for (int i = 0; i < n; i++) {
			int a = Math.max(0, i - 1) * 3, b = Math.min(n - 1, i + 1) * 3;
			float tx = spine[b] - spine[a], ty = spine[b + 1] - spine[a + 1], tz = spine[b + 2] - spine[a + 2];
			float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
			if (tl < 1.0E-6F) {
				tx = rotation[1];
				ty = rotation[4];
				tz = rotation[7];
			} else {
				tx /= tl;
				ty /= tl;
				tz /= tl;
			}
			float d = rx * tx + ry * ty + rz * tz;
			float ax = rx - tx * d, ay = ry - ty * d, az = rz - tz * d;
			float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
			ax /= al;
			ay /= al;
			az /= al;
			float bx = ay * tz - az * ty, by = az * tx - ax * tz, bz = ax * ty - ay * tx;
			int f = i * 9;
			frames[f] = ax;
			frames[f + 1] = ay;
			frames[f + 2] = az;
			frames[f + 3] = tx;
			frames[f + 4] = ty;
			frames[f + 5] = tz;
			frames[f + 6] = bx;
			frames[f + 7] = by;
			frames[f + 8] = bz;
		}
	}

	private static void emit(float[] template, ElytraChain chain, float scale, float thickness, PoseStack.Pose pose, VertexConsumer buffer,
			int light, int overlay, int color) {
		float spineX = ElytraShape.spineX(chain.side);
		float spineZ = ElytraShape.SPINE_Z;
		float k = scale / 16.0F;
		int last = chain.points - 1;
		for (int v = 0; v < template.length; v += STRIDE) {
			float row = template[v + 8];
			int r0 = Math.min((int) row, last);
			int r1 = Math.min(r0 + 1, last);
			float t = row - r0;
			int s0 = r0 * 3, s1 = r1 * 3, f0 = r0 * 9, f1 = r1 * 9;
			float lx = (template[v] - spineX) * k;
			float lz = (template[v + 2] - spineZ) * k * thickness;
			float nx = template[v + 5], ny = template[v + 6], nz = template[v + 7];
			float x = 0.0F, y = 0.0F, z = 0.0F, wx = 0.0F, wy = 0.0F, wz = 0.0F;
			for (int c = 0; c < 3; c++) {
				float p = lerp(spine[s0 + c], spine[s1 + c], t);
				float a = lerp(frames[f0 + c], frames[f1 + c], t);
				float tn = lerp(frames[f0 + 3 + c], frames[f1 + 3 + c], t);
				float b = lerp(frames[f0 + 6 + c], frames[f1 + 6 + c], t);
				float position = p + a * lx + b * lz;
				float normal = a * nx + tn * ny + b * nz;
				if (c == 0) {
					x = position;
					wx = normal;
				} else if (c == 1) {
					y = position;
					wy = normal;
				} else {
					z = position;
					wz = normal;
				}
			}
			buffer.addVertex(pose, x, y, z)
					.setColor(color)
					.setUv(template[v + 3], template[v + 4])
					.setOverlay(overlay)
					.setLight(light)
					.setNormal(pose, wx, wy, wz);
		}
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	private static float[][] template(WingMask mask, int segments) {
		float[][] cached = mask.templates.get(segments);
		if (cached == null) {
			cached = new float[][]{buildTemplate(mask, 1.0F, segments), buildTemplate(mask, -1.0F, segments)};
			mask.templates.put(segments, cached);
		}
		return cached;
	}

	private static float xEdge(float side, int res, int column) {
		float minX = ElytraShape.boxMinX(side);
		return side > 0.0F ? minX + column / (float) res : minX + COLUMNS - column / (float) res;
	}

	private static int southU(int r, int c) { return 46 * r - 1 - c; }
	private static int northU(int r, int c) { return 24 * r + c; }
	private static int westU(int r, int layer) { return 24 * r - 1 - layer; }
	private static int eastU(int r, int layer) { return 34 * r + layer; }
	private static int downU(int r, int c) { return 24 * r + c; }
	private static int upU(int r, int c) { return 34 * r + c; }
	private static int capV(int r, int layer) { return 2 * r - 1 - layer; }
	private static int sideV(int r, int j) { return 2 * r + j; }

	private static final class Grid {
		final int res, cols, rows, layers;
		final boolean[] voxels;

		Grid(int res) {
			this.res = res;
			this.cols = COLUMNS * res;
			this.rows = ROWS * res;
			this.layers = LAYERS * res;
			this.voxels = new boolean[cols * rows * layers];
		}

		int index(int c, int j, int l) {
			return (l * rows + j) * cols + c;
		}

		boolean exists(int c, int j, int l) {
			return c >= 0 && c < cols && j >= 0 && j < rows && l >= 0 && l < layers && voxels[index(c, j, l)];
		}
	}

	private static float[] buildTemplate(WingMask mask, float side, int segments) {
		int r = mask.res;
		Grid g = new Grid(r);
		int[] ownU = new int[g.voxels.length];
		int[] ownV = new int[g.voxels.length];
		for (int l = 0; l < g.layers; l++) {
			for (int j = 0; j < g.rows; j++) {
				for (int c = 0; c < g.cols; c++) {
					int i = g.index(c, j, l);
					int[][] candidates = {
							{l >= r ? southU(r, c) : northU(r, c), sideV(r, j)},
							{c == 0 ? westU(r, l) : -1, sideV(r, j)},
							{c == g.cols - 1 ? eastU(r, l) : -1, sideV(r, j)},
							{j == 0 ? downU(r, c) : -1, capV(r, l)},
							{j == g.rows - 1 ? upU(r, c) : -1, capV(r, l)},
					};
					for (int[] t : candidates) {
						if (t[0] >= 0 && mask.opaque(t[0], t[1])) {
							g.voxels[i] = true;
							ownU[i] = t[0];
							ownV[i] = t[1];
							break;
						}
					}
				}
			}
		}

		int[][] faceU = new int[6][g.voxels.length];
		int[][] faceV = new int[6][g.voxels.length];
		for (int[] f : faceU) {
			java.util.Arrays.fill(f, -1);
		}
		for (int l = 0; l < g.layers; l++) {
			for (int j = 0; j < g.rows; j++) {
				for (int c = 0; c < g.cols; c++) {
					int i = g.index(c, j, l);
					if (!g.voxels[i]) {
						continue;
					}
					if (!g.exists(c, j, l + 1)) {
						boolean painted = l == g.layers - 1 && mask.opaque(southU(r, c), sideV(r, j));
						faceU[0][i] = painted ? southU(r, c) : ownU[i];
						faceV[0][i] = painted ? sideV(r, j) : ownV[i];
					}
					if (!g.exists(c, j, l - 1)) {
						boolean painted = l == 0 && mask.opaque(northU(r, c), sideV(r, j));
						faceU[1][i] = painted ? northU(r, c) : ownU[i];
						faceV[1][i] = painted ? sideV(r, j) : ownV[i];
					}
					if (!g.exists(c - 1, j, l)) {
						boolean painted = c == 0 && mask.opaque(westU(r, l), sideV(r, j));
						faceU[2][i] = painted ? westU(r, l) : ownU[i];
						faceV[2][i] = painted ? sideV(r, j) : ownV[i];
					}
					if (!g.exists(c + 1, j, l)) {
						boolean painted = c == g.cols - 1 && mask.opaque(eastU(r, l), sideV(r, j));
						faceU[3][i] = painted ? eastU(r, l) : ownU[i];
						faceV[3][i] = painted ? sideV(r, j) : ownV[i];
					}
					if (!g.exists(c, j - 1, l)) {
						boolean painted = j == 0 && mask.opaque(downU(r, c), capV(r, l));
						faceU[4][i] = painted ? downU(r, c) : ownU[i];
						faceV[4][i] = painted ? capV(r, l) : ownV[i];
					}
					if (!g.exists(c, j + 1, l)) {
						boolean painted = j == g.rows - 1 && mask.opaque(upU(r, c), capV(r, l));
						faceU[5][i] = painted ? upU(r, c) : ownU[i];
						faceV[5][i] = painted ? capV(r, l) : ownV[i];
					}
				}
			}
		}

		FloatArrayList out = new FloatArrayList();
		for (int dir = 0; dir < 6; dir++) {
			boolean alongLayers = dir == 2 || dir == 3;
			int lines = alongLayers ? g.cols * g.rows : g.layers * g.rows;
			int length = alongLayers ? g.layers : g.cols;
			int[] us = faceU[dir];
			int[] vs = faceV[dir];
			for (int line = 0; line < lines; line++) {
				int j = line % g.rows;
				int fixed = line / g.rows;
				int m = 0;
				while (m < length) {
					int i = alongLayers ? g.index(fixed, j, m) : g.index(m, j, fixed);
					if (us[i] < 0) {
						m++;
						continue;
					}
					int start = m;
					int firstU = us[i];
					int lastU = firstU;
					int v = vs[i];
					int du = 0;
					m++;
					while (m < length) {
						int n = alongLayers ? g.index(fixed, j, m) : g.index(m, j, fixed);
						if (us[n] < 0 || vs[n] != v) {
							break;
						}
						int step = us[n] - lastU;
						if (step < -1 || step > 1 || (m - start > 1 && step != du)) {
							break;
						}
						du = step;
						lastU = us[n];
						m++;
					}
					emitRun(out, g, mask, side, segments, dir, fixed, j, start, m - 1, firstU, lastU, du, v);
				}
			}
		}
		return out.toFloatArray();
	}

	private static void emitRun(FloatArrayList out, Grid g, WingMask mask, float side, int segments, int dir, int fixed,
			int j, int from, int to, int firstU, int lastU, int du, int v) {
		float columnDir = side > 0.0F ? 1.0F : -1.0F;
		float nx = 0.0F, ny = 0.0F, nz = 0.0F;
		switch (dir) {
			case 0 -> nz = 1.0F;
			case 1 -> nz = -1.0F;
			case 2 -> nx = -columnDir;
			case 3 -> nx = columnDir;
			case 4 -> ny = -1.0F;
			default -> ny = 1.0F;
		}
		int count = to - from + 1;
		float inset = (0.5F - UV_INSET) / count;
		float u0, u1;
		if (du > 0) {
			u0 = firstU + inset;
			u1 = lastU + 1.0F - inset;
		} else if (du < 0) {
			u0 = firstU + 1.0F - inset;
			u1 = lastU + inset;
		} else {
			u0 = firstU + 0.5F - UV_INSET;
			u1 = firstU + 0.5F + UV_INSET;
		}
		float v0 = v + 0.5F - UV_INSET, v1 = v + 0.5F + UV_INSET;
		float[] px = new float[4], py = new float[4], pz = new float[4], pu = new float[4], pv = new float[4];
		int r = g.res;
		for (int k = 0; k < 4; k++) {
			int s = k == 1 || k == 2 ? 1 : 0;
			int t = k >= 2 ? 1 : 0;
			int cc, jj, ll;
			int runEdge = s == 0 ? from : to + 1;
			switch (dir) {
				case 0, 1 -> {
					cc = runEdge;
					jj = j + t;
					ll = dir == 0 ? fixed + 1 : fixed;
				}
				case 2, 3 -> {
					cc = dir == 3 ? fixed + 1 : fixed;
					jj = j + t;
					ll = runEdge;
				}
				default -> {
					cc = runEdge;
					jj = dir == 5 ? j + 1 : j;
					ll = fixed + t;
				}
			}
			px[k] = xEdge(side, r, cc);
			py[k] = ElytraShape.BOX_MIN_Y + jj / (float) r;
			pz[k] = ElytraShape.BOX_MIN_Z + ll / (float) r;
			pu[k] = s == 0 ? u0 : u1;
			pv[k] = t == 0 ? v0 : v1;
		}
		float ax = px[1] - px[0], ay = py[1] - py[0], az = pz[1] - pz[0];
		float bx = px[3] - px[0], by = py[3] - py[0], bz = pz[3] - pz[0];
		float facing = (ay * bz - az * by) * nx + (az * bx - ax * bz) * ny + (ax * by - ay * bx) * nz;
		int[] order = facing >= 0.0F ? CCW : CW;
		for (int k : order) {
			vertex(out, mask, segments, px[k], py[k], pz[k], pu[k], pv[k], nx, ny, nz);
		}
	}

	private static final int[] CCW = {0, 1, 2, 3};
	private static final int[] CW = {0, 3, 2, 1};

	private static void vertex(FloatArrayList out, WingMask mask, int segments, float x, float y, float z, float u, float v,
			float nx, float ny, float nz) {
		out.add(x);
		out.add(y);
		out.add(z);
		out.add(u / mask.width);
		out.add(v / mask.height);
		out.add(nx);
		out.add(ny);
		out.add(nz);
		out.add((y - ElytraShape.SPINE_MIN_Y) / (ElytraShape.SPINE_MAX_Y - ElytraShape.SPINE_MIN_Y) * segments);
	}
}
