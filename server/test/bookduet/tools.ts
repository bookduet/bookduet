import { createRequire } from 'node:module';

// Import this before all else: BookOrbit looks where these are as it loads, and a machine may have none of its own.
const installed = createRequire(__filename);
const { path: FFMPEG } = installed('@ffmpeg-installer/ffmpeg') as { path: string };
const { path: FFPROBE } = installed('@ffprobe-installer/ffprobe') as { path: string };
Object.assign(process.env, { FFMPEG_PATH: FFMPEG, FFPROBE_PATH: FFPROBE });

export { FFMPEG };
