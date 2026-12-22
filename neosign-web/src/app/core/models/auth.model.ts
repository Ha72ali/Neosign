export interface LoginRequest {
  email: string;
  password: string;
}

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  userId: number;
  email: string;
  fullName: string;
}

export interface CurrentUserResponse {
  userId: number;
  email: string;
  fullName: string;
  platformAdmin: boolean;
}

export interface AuthUser {
  userId: number;
  email: string;
  fullName: string;
  platformAdmin: boolean;
}
