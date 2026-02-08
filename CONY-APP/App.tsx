/**
 * Sample React Native App
 * https://github.com/facebook/react-native
 *
 * @format
 */

import React, { useEffect, useState } from 'react';
import { StatusBar, StyleSheet, useColorScheme, ActivityIndicator, View, Platform, PermissionsAndroid, Alert, NativeModules, AppState } from 'react-native';
import {
  SafeAreaProvider,
} from 'react-native-safe-area-context';
import { NavigationContainer, createNavigationContainerRef } from '@react-navigation/native';
import { createStackNavigator } from '@react-navigation/stack';
import AsyncStorage from '@react-native-async-storage/async-storage';
import Geolocation from '@react-native-community/geolocation';
import MainPage from './src/page/manage/main/MainPage';
import CouponList from './src/page/manage/couponBox/CouponList';
import Mypage from './src/page/mypage/Mypage';
import PaymentMain from './src/page/payment/main/Main';
import CouponCreate from './src/page/manage/crud/CouponCreate';
import CouponDetail from './src/page/manage/crud/CouponDetail';
import CouponModify from './src/page/manage/crud/CouponModify';
import PaymentDetail from './src/page/payment/detail/Detail';
import LoginPage from './src/page/auth/LoginPage';
import OAuthCallback from './src/page/auth/OAuthCallback';
import OAuthWebView from './src/page/auth/OAuthWebView';
import AlertPage from './src/page/mypage/AlertPage';
import MySalesPage from './src/page/sale/MySalesPage';
import GeofenceTestPage from './src/page/mypage/GeofenceTestPage';
import { COLORS } from './src/constants/colors';
import { initializeFCM, setupFCMTokenRefresh, setupForegroundMessageHandler } from './src/services/fcmService';
import notifee, { AndroidImportance } from '@notifee/react-native';
import { Linking } from 'react-native';
import { InAppBrowser } from 'react-native-inappbrowser-reborn';

const Stack = createStackNavigator();
export const navigationRef = createNavigationContainerRef();

function App() {
  const isDarkMode = useColorScheme() === 'dark';
  const [isLoading, setIsLoading] = useState(true);
  const [initialRoute, setInitialRoute] = useState<string>('LoginPage'); // 기본값 설정

  // 위치 권한 요청 (Android)
  const requestLocationPermission = async (): Promise<boolean> => {
    if (Platform.OS !== 'android') {
      // iOS는 Geolocation.requestAuthorization 사용
      return new Promise((resolve) => {
        Geolocation.requestAuthorization(
          () => resolve(true),
          () => resolve(false)
        );
      });
    }

    try {
      // 이미 권한이 있는지 확인
      const fineLocation = await PermissionsAndroid.check(
        PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION
      );
      const coarseLocation = await PermissionsAndroid.check(
        PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION
      );

      // 포그라운드 위치 권한이 없으면 먼저 요청
      if (!fineLocation && !coarseLocation) {
        const granted = await PermissionsAndroid.requestMultiple([
          PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION,
          PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION,
        ]);

        const hasForegroundPermission = 
          granted[PermissionsAndroid.PERMISSIONS.ACCESS_FINE_LOCATION] ===
            PermissionsAndroid.RESULTS.GRANTED ||
          granted[PermissionsAndroid.PERMISSIONS.ACCESS_COARSE_LOCATION] ===
            PermissionsAndroid.RESULTS.GRANTED;

        if (!hasForegroundPermission) {
          return false;
        }
      }

      // 포그라운드 위치 권한이 있으면 백그라운드 위치 권한 확인 및 요청
      const backgroundLocation = await PermissionsAndroid.check(
        PermissionsAndroid.PERMISSIONS.ACCESS_BACKGROUND_LOCATION
      );

      if (!backgroundLocation) {
        // Android 10 (API 29) 이상에서만 백그라운드 위치 권한 요청
        if (Platform.Version >= 29) {
          try {
            const bgGranted = await PermissionsAndroid.request(
              PermissionsAndroid.PERMISSIONS.ACCESS_BACKGROUND_LOCATION
            );
            if (bgGranted === PermissionsAndroid.RESULTS.GRANTED) {
              console.log('[App] 백그라운드 위치 권한이 허용되었습니다.');
              return true;
            } else {
              console.log('[App] 백그라운드 위치 권한이 거부되었습니다.');
              // 백그라운드 권한이 없어도 포그라운드 권한은 있으므로 true 반환
              return true;
            }
          } catch (bgErr) {
            console.warn('[App] 백그라운드 위치 권한 요청 오류:', bgErr);
            // 에러가 나도 포그라운드 권한은 있으므로 true 반환
            return true;
          }
        }
      }

      return true;
    } catch (err) {
      console.warn('[App] 위치 권한 요청 오류:', err);
      return false;
    }
  };

  useEffect(() => {
    const checkAuth = async () => {
      try {
        const accessToken = await AsyncStorage.getItem('accessToken');
        if (accessToken) {
          setInitialRoute('MainPage');
          
          // 위젯을 위한 토큰 및 API URL 저장
          if (Platform.OS === 'android' && NativeModules.WidgetModule) {
            try {
              NativeModules.WidgetModule.saveAccessToken(accessToken);
              const { API_BASE_URL } = require('./src/constants/api');
              NativeModules.WidgetModule.saveApiBaseUrl(API_BASE_URL);
            } catch (e) {
              console.log('[App] 위젯 모듈 초기화 실패:', e);
            }
          }
          
          // 로그인된 사용자에게 위치 권한 요청
          // 약간의 지연을 두어 앱이 완전히 로드된 후 권한 요청
          setTimeout(async () => {
            try {
              const hasPermission = await requestLocationPermission();
              if (!hasPermission) {
                console.log('[App] 위치 권한이 거부되었습니다.');
              } else {
                console.log('[App] 위치 권한이 허용되었습니다.');
              }
            } catch (error) {
              console.error('[App] 위치 권한 요청 오류:', error);
            }
          }, 1000);
        } else {
          setInitialRoute('LoginPage');
        }
      } catch (error) {
        console.error('[App] 인증 확인 오류:', error);
        setInitialRoute('LoginPage');
      } finally {
        setIsLoading(false);
      }
    };

    // FCM 초기화
    const initFCM = async () => {
      try {
        // FCM 토큰 새로고침 리스너 설정
        setupFCMTokenRefresh();
        
        // 포그라운드 메시지 핸들러 설정 (앱이 열려있을 때 알림 표시)
        setupForegroundMessageHandler(async (remoteMessage) => {
          console.log('[App] 포그라운드 알림 수신:', remoteMessage);
          
          // Android 알림 채널 생성
          if (Platform.OS === 'android') {
            const channelId = await notifee.createChannel({
              id: 'default',
              name: 'Default Channel',
              importance: AndroidImportance.HIGH,
            });

            // 포그라운드 알림 표시
            await notifee.displayNotification({
              title: remoteMessage.notification?.title || '알림',
              body: remoteMessage.notification?.body || '',
              android: {
                channelId,
                importance: AndroidImportance.HIGH,
                pressAction: {
                  id: 'default',
                },
              },
            });
          }
        });
        
        // FCM 초기화 및 토큰 받기 (로그인 상태 확인 후)
        setTimeout(async () => {
          const accessToken = await AsyncStorage.getItem('accessToken');
          if (accessToken) {
            // 로그인된 상태면 FCM 초기화 및 토큰 등록
            console.log('[App] 로그인 상태 확인됨, FCM 초기화 및 토큰 등록 시작');
            await initializeFCM(true); // 토큰 등록 포함
          } else {
            // 로그인되지 않은 상태면 FCM만 초기화 (토큰은 받지만 등록은 안 함)
            console.log('[App] 로그인되지 않음, FCM 초기화만 수행 (토큰 등록은 로그인 후)');
            await initializeFCM(false); // 토큰 등록 없이 초기화만
          }
        }, 2000); // 앱이 완전히 로드된 후 초기화
      } catch (error) {
        console.error('[App] FCM 초기화 오류:', error);
      }
    };

    const handleOAuthDeepLink = async (url: string) => {
      try {
        console.log('[App] OAuth Deep Link 처리 시작:', url);

        // conyapp://oauth/callback?accessToken=xxx&refreshToken=yyy 파싱
        if (!url.includes('conyapp://oauth/callback')) {
          console.log('[App] OAuth 콜백 URL이 아님');
          return;
        }

        const queryString = url.split('?')[1];
        if (!queryString) {
          console.log('[App] 쿼리 파라미터 없음');
          return;
        }

        // URLSearchParams 대신 수동 파싱
        const params: { [key: string]: string } = {};
        queryString.split('&').forEach(param => {
          const [key, value] = param.split('=');
          if (key && value) {
            params[key] = value;
          }
        });

        const accessToken = params['accessToken'];
        const refreshToken = params['refreshToken'];

        if (accessToken && refreshToken) {
          // URL 디코딩 (백엔드에서 인코딩했으므로)
          const decodedAccessToken = decodeURIComponent(accessToken);
          const decodedRefreshToken = decodeURIComponent(refreshToken);

          console.log('[App] 토큰 받음 - Access Token:', decodedAccessToken.substring(0, 20) + '...');

          // AsyncStorage에 저장
          await AsyncStorage.multiSet([
            ['accessToken', decodedAccessToken],
            ['refreshToken', decodedRefreshToken],
          ]);
          
          // 위젯을 위한 토큰 및 API URL 저장
          if (Platform.OS === 'android' && NativeModules.WidgetModule) {
            try {
              NativeModules.WidgetModule.saveAccessToken(decodedAccessToken);
              const { API_BASE_URL } = require('./src/constants/api');
              NativeModules.WidgetModule.saveApiBaseUrl(API_BASE_URL);
            } catch (e) {
              console.log('[App] 위젯 모듈 초기화 실패:', e);
            }
          }

          console.log('[App] 토큰 저장 완료');

          // InAppBrowser 닫기
          if (await InAppBrowser.isAvailable()) {
            InAppBrowser.close();
          }

          // 메인 페이지로 이동
          if (navigationRef.isReady()) {
            (navigationRef as any).reset({
              index: 0,
              routes: [{ name: 'MainPage' }],
            });
          }

          Alert.alert('로그인 성공', '구글 로그인이 완료되었습니다.');
        } else {
          console.log('[App] 토큰이 URL에 없음');
          Alert.alert('오류', '로그인 정보를 받을 수 없습니다.');
        }
      } catch (error) {
        console.error('[App] OAuth Deep Link 처리 오류:', error);
        Alert.alert('오류', '로그인 처리 중 오류가 발생했습니다.');
      }
  };

    // Deep Link 처리
    const handleDeepLink = async (event: { url: string }) => {
      const { url } = event;
      console.log('[App] 포착된 딥링크 URL:', url);
      
      // OAuth 콜백 처리
      if (url.includes('conyapp://oauth/callback')) {
        await handleOAuthDeepLink(url);
        return;
      }
      
      // conyapp://oauth 주소인지 확인 (AndroidManifest.xml 설정과 일치해야 함)
      if (url.startsWith('conyapp://oauth')) {
        try {
          // 1. 브라우저가 열려 있다면 닫기 (깔끔한 UX)
          if (await InAppBrowser.isAvailable()) {
            InAppBrowser.close();
          }

          // 2. 콜백 페이지로 이동하며 데이터 전달
          // 딥링크에 포함된 전체 URL을 OAuthCallback 페이지로 넘김
          console.log('[App] OAuth 인증 성공, 콜백 처리 시작');
        } catch (error) {
          console.error('[App] 딥링크 처리 중 오류:', error);
        }
      }
    };

  const subscription = Linking.addEventListener('url', handleDeepLink);

  Linking.getInitialURL().then((url) => {
    if (url) handleDeepLink({ url });
  });
  
  checkAuth();
  initFCM();

  return () => {
    subscription.remove();
  }
}, []);

  // 위젯에서 전달된 Intent 처리
  useEffect(() => {
    if (Platform.OS !== 'android') return;

    const handleWidgetIntent = async () => {
      try {
        const { NativeModules } = require('react-native');
        if (!NativeModules.WidgetModule) return;

        // SharedPreferences에서 위젯 Intent 데이터 읽기
        const { NativeModules: RNModules } = require('react-native');
        const SharedPreferences = RNModules.SharedPreferences || {
          getString: async () => null,
        };

        // MainActivity에서 저장한 gifticonId 읽기
        const gifticonId = await new Promise<number | null>((resolve) => {
          if (RNModules.SharedPreferences) {
            RNModules.SharedPreferences.getString('WidgetIntent', 'gifticonId', (value: string | null) => {
              resolve(value ? parseInt(value, 10) : null);
            });
          } else {
            resolve(null);
          }
        });

        if (gifticonId && gifticonId > 0 && navigationRef.isReady()) {
          // CouponDetail로 이동
          (navigationRef as any).navigate('CouponDetail', { id: gifticonId });
          
          // Intent 데이터 초기화
          if (RNModules.SharedPreferences) {
            RNModules.SharedPreferences.remove('WidgetIntent', 'gifticonId');
          }
        }
      } catch (error) {
        console.error('[App] 위젯 Intent 처리 오류:', error);
      }
    };

    // 앱이 포그라운드로 올 때마다 확인
    const subscription = AppState.addEventListener('change', (nextAppState) => {
      if (nextAppState === 'active') {
        handleWidgetIntent();
      }
    });

    // 초기 로드 시에도 확인 (로딩 완료 후)
    if (!isLoading && navigationRef.isReady()) {
      handleWidgetIntent();
    }

    return () => {
      subscription.remove();
    };
  }, [isLoading]);

  if (isLoading) {
    return (
      <SafeAreaProvider>
        <View style={styles.loadingContainer}>
          <ActivityIndicator size="large" color={COLORS.primary} />
        </View>
      </SafeAreaProvider>
    );
  }

  return (
    <SafeAreaProvider>
      <NavigationContainer ref={navigationRef}>
        <StatusBar barStyle={isDarkMode ? 'light-content' : 'dark-content'} />
        <Stack.Navigator
          initialRouteName={initialRoute}
          screenOptions={{
            headerShown: false,
          }}
        >
          {/* 웹과 동일한 라우팅 구조 */}
          <Stack.Screen name="MainPage" component={MainPage} />
          <Stack.Screen name="CouponList" component={CouponList} />
          <Stack.Screen name="Mypage" component={Mypage} />
          <Stack.Screen name="PaymentMain" component={PaymentMain} />
          <Stack.Screen name="CouponCreate" component={CouponCreate} />
          <Stack.Screen name="CouponDetail" component={CouponDetail} />
          <Stack.Screen name="CouponModify" component={CouponModify} />
          <Stack.Screen name="PaymentDetail" component={PaymentDetail} />
          <Stack.Screen name="LoginPage" component={LoginPage} />
          <Stack.Screen name="OAuthCallback" component={OAuthCallback} />
          <Stack.Screen name="OAuthWebView" component={OAuthWebView} />
          <Stack.Screen name="AlertPage" component={AlertPage} />
          <Stack.Screen name="MySalesPage" component={MySalesPage} />
          <Stack.Screen name="GeofenceTestPage" component={GeofenceTestPage} />
        </Stack.Navigator>
      </NavigationContainer>
    </SafeAreaProvider>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: '#f5f5f5'
  },
  loadingContainer: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
    backgroundColor: COLORS.white,
  },
});

export default App;
