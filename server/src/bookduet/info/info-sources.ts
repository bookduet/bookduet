import { Inject, Injectable, Optional } from '@nestjs/common';

import { ProviderRegistry } from '../../modules/metadata-fetch/provider-registry';
import { externalSource } from './external-source';
import type { InfoSource } from './info-source';

export const BUILT_IN = Symbol('BUILT_IN');

/** Every source there is: ours, and the outside services an admin added to BookOrbit. */
@Injectable()
export class InfoSources {
  constructor(
    @Inject(BUILT_IN) private readonly builtIn: InfoSource[],
    @Optional() private readonly providers?: ProviderRegistry,
  ) {}

  all(): InfoSource[] {
    const ours = new Set(this.builtIn.map((source) => source.id));
    const outside = (this.providers?.all() ?? []).filter((provider) => provider.source === 'external' && !ours.has(provider.key));
    return [...this.builtIn, ...outside.map(externalSource)];
  }

  find(id: string): InfoSource | undefined {
    return this.all().find((source) => source.id === id);
  }
}
