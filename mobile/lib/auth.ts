import { api } from './api';
import * as SecureStore from 'expo-secure-store';

export async function mockLogin(
  user_id: string,
  role: 'student' | 'prof' | 'csr' | 'citizen'
) {
  const { data } = await api.post('/api/v1/auth/mock-login', { user_id, role });
  await SecureStore.setItemAsync('jwt', data.token);
  await SecureStore.setItemAsync('role', data.role);
  await SecureStore.setItemAsync('user_id', data.user_id);
  return data; // {token, user_id, role}
}

export async function getToken() {
  return SecureStore.getItemAsync('jwt');
}

export async function logout() {
  await SecureStore.deleteItemAsync('jwt');
}
