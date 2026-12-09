import { ArrayMaxSize, IsArray, IsIn, IsInt, IsString, Matches, Max, MaxLength, Min, ValidateNested, IsOptional } from 'class-validator';
import { Type } from 'class-transformer';
import { Body, Controller, ForbiddenException, Get, HttpCode, Inject, Module, Post, Query, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { Pool } from 'pg';
import { AccountService } from '../account/account.service';
import { AuthGuard, UserId } from '../auth/auth.guard';
import { PG } from '../db/db.module';

/** Whitelist mirrors the on-device IndicatorCategory enum. Free text is rejected so nothing sensitive can be smuggled in. */
export const INDICATORS = ['RECORDING_TOOL_FOREGROUND', 'RECORDING_TOOL_INSTALLED', 'REMOTE_ACCESS_TOOL_INSTALLED', 'CONCURRENT_AUDIO_CAPTURE', 'AUDIO_ROUTE_CHANGE'];
export const SOURCES = ['ANDROID_SCREEN_RECORDING_CALLBACK', 'IOS_SCREEN_CAPTURE_STATE', 'TELEPHONY_CALL_STATE', 'AUDIO_ROUTING', 'AUDIO_RECORDING_CALLBACK', 'NOTIFICATION_LISTENER', 'FOREGROUND_APP', 'INSTALLED_APP_SCAN', 'MONITOR_COVERAGE', 'USER_ACTION', 'ENGINE'];

export class SyncItemDto {
  @IsString() @Matches(/^[A-Za-z0-9-]{8,64}$/) id!: string;
  @IsInt() @Min(0) @Max(4_102_444_800_000) timestamp!: number;
  @IsIn(['CONFIRMED', 'SUSPICIOUS', 'UNKNOWN', 'CLEAR']) classification!: string;
  @IsIn(['RAISED', 'RESOLVED']) phase!: string;
  @IsIn(SOURCES) source!: string;
  @IsOptional() @IsArray() @ArrayMaxSize(5) @IsIn(INDICATORS, { each: true }) indicators?: string[];
}
export class SyncUpDto {
  @IsArray() @ArrayMaxSize(500) @ValidateNested({ each: true }) @Type(() => SyncItemDto) items!: SyncItemDto[];
}
export class SyncQueryDto {
  @IsOptional() @Type(() => Number) @IsInt() @Min(0) since?: number;
}

@ApiTags('sync')
@ApiBearerAuth()
@UseGuards(AuthGuard)
@Controller('v1/sync')
export class SyncController {
  constructor(@Inject(PG) private readonly pool: Pool, private readonly accounts: AccountService) {}

  /** Server-enforced: sync is Premium AND explicitly consented. Neither is trusted from the client. */
  private async assertAllowed(userId: string) {
    if (!(await this.accounts.isPremium(userId))) throw new ForbiddenException('Premium required');
    if (!(await this.accounts.consents(userId)).sync) throw new ForbiddenException('Sync consent not given');
  }

  @Post('incidents') @HttpCode(204)
  async up(@UserId() uid: string, @Body() b: SyncUpDto) {
    await this.assertAllowed(uid);
    for (const i of b.items) {
      await this.pool.query(
        `INSERT INTO synced_incidents(user_id, id, ts, classification, phase, source, indicators) VALUES ($1,$2,$3,$4,$5,$6,$7)
         ON CONFLICT (user_id, id) DO UPDATE SET phase = EXCLUDED.phase`,
        [uid, i.id, i.timestamp, i.classification, i.phase, i.source, i.indicators ?? []]);
    }
  }

  @Get('incidents')
  async down(@UserId() uid: string, @Query() q: SyncQueryDto) {
    await this.assertAllowed(uid);
    const { rows } = await this.pool.query(
      'SELECT id, ts AS timestamp, classification, phase, source, indicators FROM synced_incidents WHERE user_id = $1 AND ts >= $2 ORDER BY ts LIMIT 1000',
      [uid, q.since ?? 0]);
    return rows.map((r) => ({ ...r, timestamp: Number(r.timestamp) }));
  }
}

@Module({ controllers: [SyncController] })
export class SyncModule {}
