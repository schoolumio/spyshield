import { Body, Controller, Delete, Get, HttpCode, Post, Put, UseGuards } from '@nestjs/common';
import { ApiBearerAuth, ApiTags } from '@nestjs/swagger';
import { IsIn, IsString, MaxLength, MinLength } from 'class-validator';
import { ClientIp, AuthGuard, UserId } from '../auth/auth.guard';
import { ConsentsDto } from '../auth/dto';
import { AccountService } from './account.service';

export class DeviceDto {
  @IsIn(['android', 'ios']) platform!: 'android' | 'ios';
  @IsString() @MinLength(8) @MaxLength(4096) pushToken!: string;
  @IsString() @MaxLength(32) appVersion!: string;
}

@ApiTags('account')
@ApiBearerAuth()
@UseGuards(AuthGuard)
@Controller('v1')
export class AccountController {
  constructor(private readonly svc: AccountService) {}

  @Get('me') me(@UserId() id: string) { return this.svc.me(id); }
  @Delete('me') @HttpCode(204) async remove(@UserId() id: string, @ClientIp() ip: string) { await this.svc.deleteAccount(id, ip); }
  @Get('me/export') export(@UserId() id: string, @ClientIp() ip: string) { return this.svc.export(id, ip); }
  @Get('me/consents') consents(@UserId() id: string) { return this.svc.consents(id); }
  @Put('me/consents') setConsents(@UserId() id: string, @Body() b: ConsentsDto, @ClientIp() ip: string) { return this.svc.setConsents(id, b, ip); }
  @Post('devices') @HttpCode(204) async device(@UserId() id: string, @Body() b: DeviceDto) { await this.svc.registerDevice(id, b); }
}
