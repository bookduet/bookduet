import { voicesConfig } from './voices.config';

describe('Where the voices are', () => {
  afterEach(() => vi.unstubAllEnvs());

  it.each([
    [undefined, []],
    [' ', []],
    ['http://voices-gpu:8080/', ['http://voices-gpu:8080']],
    ['http://voices-gpu:8080, http://voices-mac:8090 ,', ['http://voices-gpu:8080', 'http://voices-mac:8090']],
  ])('is one address, several or none: %s', (value, cardUrls) => {
    vi.stubEnv('VOICES_GPU_URL', value);
    vi.stubEnv('VOICES_URL', undefined);
    expect(voicesConfig()).toEqual({ engineUrl: undefined, cardUrls });
  });
});
