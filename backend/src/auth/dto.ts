import { IsEmail, IsString, MaxLength, MinLength, IsBoolean, IsOptional } from 'class-validator';

export class CredentialsDto {
  @IsEmail() @MaxLength(254) email!: string;
  @IsString() @MinLength(1) @MaxLength(128) password!: string;
}

export class RefreshDto {
  @IsString() @MinLength(20) @MaxLength(200) refreshToken!: string;
}

export class TokenPairDto {
  accessToken!: string;
  refreshToken!: string;
  expiresIn!: number;
}

export class ConsentsDto {
  @IsBoolean() analytics!: boolean;
  @IsBoolean() sync!: boolean;
  @IsBoolean() assistant!: boolean;
}

export class OptionalConsentsDto {
  @IsOptional() @IsBoolean() analytics?: boolean;
  @IsOptional() @IsBoolean() sync?: boolean;
  @IsOptional() @IsBoolean() assistant?: boolean;
}
