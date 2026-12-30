import { Module } from '@nestjs/common';

import { ShelfRepository } from './shelf.repository';
import { ShelfService } from './shelf.service';

@Module({ providers: [ShelfService, ShelfRepository], exports: [ShelfService] })
export class ShelfModule {}
