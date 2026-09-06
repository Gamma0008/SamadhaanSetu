import { useState } from 'react';
import { View, TextInput, Text, Pressable } from 'react-native';
import { Picker } from '@react-native-picker/picker';
import { mockLogin } from '../../lib/auth';

export default function Login({ router }: { router: { push: (p: string) => void } }) {
  const [uid, setUid] = useState('prof-01');
  const [role, setRole] = useState('prof');
  return (
    <View style={{ flex: 1, backgroundColor: 'white', padding: 24, justifyContent: 'center' }}>
      <Text style={{ fontSize: 20, fontWeight: '700', color: '#111827', marginBottom: 16 }}>
        SamadhaanSetu Login (Mock)
      </Text>
      <View style={{ borderWidth: 1, borderColor: '#e5e7eb', borderRadius: 6, marginBottom: 12 }}>
        <Picker selectedValue={role} onValueChange={setRole}>
          <Picker.Item label="Professor" value="prof" />
          <Picker.Item label="Student" value="student" />
          <Picker.Item label="CSR" value="csr" />
          <Picker.Item label="Citizen" value="citizen" />
        </Picker>
      </View>
      <TextInput
        placeholder="user_id e.g. prof-01"
        value={uid}
        onChangeText={setUid}
        style={{
          borderWidth: 1,
          borderColor: '#e5e7eb',
          borderRadius: 6,
          padding: 12,
          marginBottom: 12,
          color: '#111827',
        }}
        placeholderTextColor="#6b7280"
      />
      <Pressable
        onPress={async () => {
          await mockLogin(uid, role as 'student' | 'prof' | 'csr' | 'citizen');
          router.push('/');
        }}
        style={{ backgroundColor: '#111827', borderRadius: 6, padding: 14 }}
      >
        <Text style={{ color: 'white', textAlign: 'center', fontWeight: '600' }}>Login Mock</Text>
      </Pressable>
    </View>
  );
}
