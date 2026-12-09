import { Body, Controller, HttpCode, Post } from '@nestjs/common';
import { ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { ClientIp } from './auth.guard';
import { AuthService } from './auth.service';
import { CredentialsDto, RefreshDto, TokenPairDto } from './dto';

// Resolved per request so the limit follows configuration rather than import-time state.
const authLimit = () => ({ default: { limit: () => Number(process.env.THROTTLE_AUTH_LIMIT ?? 10), ttl: 60_000 } });

@ApiTags('auth')
@Controller('v1/auth')
export class AuthController {
  constructor(private readonly auth: AuthService) {}

  @Post('register') @Throttle(authLimit())
  register(@Body() b: CredentialsDto, @ClientIp() ip: string): Promise<TokenPairDto> { return this.auth.register(b.email, b.password, ip); }

  @Post('login') @HttpCode(200) @Throttle(authLimit())
  login(@Body() b: CredentialsDto, @ClientIp() ip: string): Promise<TokenPairDto> { return this.auth.login(b.email, b.password, ip); }

  /** Exchanges a refresh token for a new pair. The presented token is retired (rotation). */
  @Post('refresh') @HttpCode(200) @Throttle(authLimit())
  refresh(@Body() b: RefreshDto, @ClientIp() ip: string): Promise<TokenPairDto> { return this.auth.refresh(b.refreshToken, ip); }

  @Post('logout') @HttpCode(204) @Throttle(authLimit())
  async logout(@Body() b: RefreshDto): Promise<void> { await this.auth.logout(b.refreshToken); }
}
