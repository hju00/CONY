import messaging from '@react-native-firebase/messaging';
import firebase from '@react-native-firebase/app';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { API_BASE_URL } from '@/constants/api';
import { Platform, PermissionsAndroid } from 'react-native';

/**
 * Firebase가 초기화되었는지 확인
 */
function isFirebaseInitialized(): boolean {
  try {
    firebase.app();
    return true;
  } catch (error) {
    return false;
  }
}

/**
 * Firebase가 초기화될 때까지 대기
 */
async function waitForFirebaseInit(maxWaitMs: number = 5000): Promise<boolean> {
  const startTime = Date.now();
  while (Date.now() - startTime < maxWaitMs) {
    if (isFirebaseInitialized()) {
      return true;
    }
    await new Promise<void>(resolve => setTimeout(() => resolve(), 100));
  }
  return isFirebaseInitialized();
}

/**
 * FCM 토큰을 백엔드에 등록
 */
export async function registerFcmTokenToBackend(token: string): Promise<void> {
  try {
    const accessToken = await AsyncStorage.getItem('accessToken');
    if (!accessToken) {
      console.log('[FCM] 로그인되지 않아 토큰 등록을 건너뜁니다.');
      return;
    }

    const response = await fetch(`${API_BASE_URL}/v1/users/fcm-token`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Authorization': `Bearer ${accessToken}`,
      },
      body: JSON.stringify({ fcmToken: token }),
    });

    if (response.ok) {
      console.log('[FCM] 토큰이 백엔드에 등록되었습니다.');
    } else {
      console.error('[FCM] 토큰 등록 실패:', response.status, response.statusText);
    }
  } catch (error) {
    console.error('[FCM] 토큰 등록 중 오류:', error);
  }
}

/**
 * FCM 알림 권한 요청 (Android)
 */
export async function requestFcmPermission(): Promise<boolean> {
  if (Platform.OS === 'android') {
    try {
      // Android 13 이상에서만 POST_NOTIFICATIONS 권한 필요
      if (Platform.Version >= 33) {
        const granted = await PermissionsAndroid.request(
          PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS
        );
        const isGranted = granted === PermissionsAndroid.RESULTS.GRANTED;
        if (!isGranted) {
          console.warn('[FCM] 알림 권한이 거부되었습니다. 설정에서 수동으로 허용해주세요.');
        }
        return isGranted;
      }
      // Android 12 이하는 자동으로 권한 있음
      return true;
    } catch (err) {
      console.error('[FCM] 권한 요청 오류:', err);
      return false;
    }
  }
  // iOS는 자동으로 권한 요청
  try {
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않아 권한 요청을 건너뜁니다.');
      return false;
    }
    const authStatus = await messaging().requestPermission();
    const isAuthorized = authStatus === messaging.AuthorizationStatus.AUTHORIZED ||
                         authStatus === messaging.AuthorizationStatus.PROVISIONAL;
    if (!isAuthorized) {
      console.warn('[FCM] 알림 권한이 거부되었습니다. 설정에서 수동으로 허용해주세요.');
    }
    return isAuthorized;
  } catch (error) {
    console.warn('[FCM] 권한 요청 중 경고:', error);
    return false;
  }
}

/**
 * 현재 알림 권한 상태 확인
 */
export async function checkNotificationPermission(): Promise<boolean> {
  if (Platform.OS === 'android') {
    if (Platform.Version >= 33) {
      const result = await PermissionsAndroid.check(
        PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS
      );
      return result;
    }
    // Android 12 이하는 항상 true
    return true;
  }
  // iOS
  try {
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않아 권한 확인을 건너뜁니다.');
      return false;
    }
    const authStatus = await messaging().hasPermission();
    return authStatus === messaging.AuthorizationStatus.AUTHORIZED ||
           authStatus === messaging.AuthorizationStatus.PROVISIONAL;
  } catch (error) {
    console.warn('[FCM] 권한 확인 중 경고:', error);
    return false;
  }
}

/**
 * FCM 초기화 및 토큰 받기
 * @param registerToBackend 백엔드에 토큰 등록 여부 (기본값: true)
 */
export async function initializeFCM(registerToBackend: boolean = true): Promise<string | null> {
  try {
    // Firebase가 초기화될 때까지 대기
    const isInitialized = await waitForFirebaseInit(5000);
    if (!isInitialized) {
      console.error('[FCM] Firebase 초기화 대기 시간 초과');
      return null;
    }

    // iOS에서 원격 알림을 받기 위해 디바이스 등록 (필수)
    if (Platform.OS === 'ios') {
      try {
        await messaging().registerDeviceForRemoteMessages();
        console.log('[FCM] iOS 디바이스 등록 완료');
      } catch (error: any) {
        // 이미 등록된 경우 에러가 발생할 수 있음
        if (error.code !== 'messaging/already-registered') {
          console.warn('[FCM] iOS 디바이스 등록 중 경고:', error);
        }
      }
    }

    // 알림 권한 요청
    const hasPermission = await requestFcmPermission();
    if (!hasPermission) {
      console.log('[FCM] 알림 권한이 거부되었습니다.');
      return null;
    }

    // FCM 토큰 받기
    const token = await messaging().getToken();
    if (token) {
      console.log('[FCM] 토큰 받기 성공:', token.substring(0, 20) + '...');
      
      // AsyncStorage에 저장
      await AsyncStorage.setItem('fcmToken', token);
      
      // 백엔드에 등록 (로그인 상태일 때만)
      if (registerToBackend) {
        await registerFcmTokenToBackend(token);
      } else {
        console.log('[FCM] 로그인 전이므로 토큰 등록을 건너뜁니다. (로그인 후 자동 등록됨)');
      }
      
      return token;
    } else {
      console.log('[FCM] 토큰을 받을 수 없습니다.');
      return null;
    }
  } catch (error) {
    console.error('[FCM] 초기화 오류:', error);
    return null;
  }
}

/**
 * FCM 토큰 새로고침 (토큰이 변경되었을 때)
 */
export function setupFCMTokenRefresh(): void {
  try {
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않아 토큰 새로고침 리스너 설정을 건너뜁니다.');
      return;
    }
    messaging().onTokenRefresh(async (token) => {
      console.log('[FCM] 토큰이 새로고침되었습니다:', token.substring(0, 20) + '...');
      await AsyncStorage.setItem('fcmToken', token);
      await registerFcmTokenToBackend(token);
    });
  } catch (error) {
    console.warn('[FCM] 토큰 새로고침 리스너 설정 중 경고:', error);
  }
}

/**
 * 백그라운드 메시지 핸들러 설정
 * 앱이 백그라운드에 있을 때 알림을 받으면 호출됨
 * React Native Firebase는 이 함수를 index.js에서 호출해야 합니다.
 */
export function setupBackgroundMessageHandler(): void {
  try {
    // Firebase가 초기화되었는지 확인
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않았습니다. 잠시 후 다시 시도합니다.');
      // 비동기로 재시도
      setTimeout(() => {
        try {
          if (isFirebaseInitialized()) {
            messaging().setBackgroundMessageHandler(async (remoteMessage) => {
              console.log('[FCM] 백그라운드 메시지:', remoteMessage);
            });
            console.log('[FCM] 백그라운드 메시지 핸들러 설정 완료 (재시도 성공)');
          }
        } catch (retryError) {
          console.warn('[FCM] 백그라운드 메시지 핸들러 재시도 실패:', retryError);
        }
      }, 1000);
      return;
    }
    
    messaging().setBackgroundMessageHandler(async (remoteMessage) => {
      console.log('[FCM] 백그라운드 메시지:', remoteMessage);
      // 백그라운드 알림은 자동으로 표시됨
      // 추가 처리가 필요하면 여기에 작성
    });
    console.log('[FCM] 백그라운드 메시지 핸들러 설정 완료');
  } catch (error) {
    // Firebase가 아직 초기화되지 않았을 수 있지만,
    // React Native Firebase는 네이티브 레벨에서 자동으로 초기화되므로
    // 실제로는 문제가 없을 수 있습니다.
    // 에러를 다시 throw하지 않고 로그만 남깁니다.
    console.warn('[FCM] 백그라운드 메시지 핸들러 설정 중 경고:', error);
    // 에러를 무시하고 계속 진행합니다.
  }
}

/**
 * 포그라운드 메시지 핸들러 설정
 * 앱이 포그라운드에 있을 때 알림을 받으면 호출됨
 */
export function setupForegroundMessageHandler(
  onMessage: (message: any) => void
): () => void {
  try {
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않아 포그라운드 메시지 핸들러 설정을 건너뜁니다.');
      // 빈 unsubscribe 함수 반환
      return () => {};
    }
    const unsubscribe = messaging().onMessage(async (remoteMessage) => {
      console.log('[FCM] 포그라운드 메시지:', remoteMessage);
      onMessage(remoteMessage);
    });

    return unsubscribe;
  } catch (error) {
    console.warn('[FCM] 포그라운드 메시지 핸들러 설정 중 경고:', error);
    return () => {};
  }
}

/**
 * 알림 탭 핸들러 설정
 * 사용자가 알림을 탭했을 때 호출됨
 */
export function setupNotificationOpenedHandler(
  onNotificationOpened: (message: any) => void
): () => void {
  try {
    if (!isFirebaseInitialized()) {
      console.warn('[FCM] Firebase가 아직 초기화되지 않아 알림 탭 핸들러 설정을 건너뜁니다.');
      return () => {};
    }
    const unsubscribe = messaging().onNotificationOpenedApp((remoteMessage) => {
      console.log('[FCM] 알림 탭됨 (앱이 백그라운드):', remoteMessage);
      onNotificationOpened(remoteMessage);
    });

    // 앱이 종료된 상태에서 알림을 탭한 경우
    messaging()
      .getInitialNotification()
      .then((remoteMessage) => {
        if (remoteMessage) {
          console.log('[FCM] 알림 탭됨 (앱이 종료됨):', remoteMessage);
          onNotificationOpened(remoteMessage);
        }
      });

    return unsubscribe;
  } catch (error) {
    console.warn('[FCM] 알림 탭 핸들러 설정 중 경고:', error);
    return () => {};
  }
}
