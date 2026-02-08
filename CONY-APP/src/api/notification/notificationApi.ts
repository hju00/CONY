import { API_ENDPOINTS, API_BASE_URL } from '@/constants/api';
import AsyncStorage from '@react-native-async-storage/async-storage';
import type { NotificationResponseDto } from '@/types/notification/notification';
import type { ApiResponse } from '@/types/gifticon/gifticon';

/**
 * 내 알림 목록 조회
 */
export const getMyNotifications = async (): Promise<NotificationResponseDto[]> => {
  const token = await AsyncStorage.getItem('accessToken');
  
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  
  const url = `${API_BASE_URL}${API_ENDPOINTS.NOTIFICATIONS}`;
  console.log(`[notificationApi] GET ${url}`);
  
  try {
    const response = await fetch(url, {
      method: 'GET',
      headers,
    });
    
    console.log(`[notificationApi] 응답 상태: ${response.status} ${response.statusText}`);
    
    if (!response.ok) {
      let errorMessage = `HTTP ${response.status}: ${response.statusText}`;
      try {
        const errorText = await response.text();
        if (errorText) {
          try {
            const errorJson = JSON.parse(errorText);
            if (errorJson.message) {
              errorMessage = errorJson.message;
            } else if (errorJson.status) {
              errorMessage = errorJson.status;
            }
            console.error('[notificationApi] 에러 응답:', errorJson);
          } catch {
            if (errorText.length < 200) {
              errorMessage = errorText;
            }
          }
        }
      } catch {
        // 에러 처리 실패
      }
      throw new Error(errorMessage);
    }
    
    const responseData: any = await response.json();
    console.log('[notificationApi] 응답 데이터:', JSON.stringify(responseData, null, 2));
    
    // 백엔드 ApiResponse 형식: { status: "SUCCESS", message: "...", data: [...] }
    if (responseData.status === 'SUCCESS' && responseData.data) {
      return responseData.data as NotificationResponseDto[];
    } else if (responseData.head && responseData.body) {
      // 기존 형식: { head: { retcode, retmsg }, body: [...] }
      return responseData.body as NotificationResponseDto[];
    } else if (Array.isArray(responseData)) {
      // 배열이 직접 반환되는 경우
      return responseData as NotificationResponseDto[];
    } else {
      console.error('[notificationApi] 예상치 못한 응답 형식:', responseData);
      throw new Error('서버 응답 형식이 올바르지 않습니다.');
    }
  } catch (error) {
    if (error instanceof Error) {
      throw error;
    }
    throw new Error('알림 목록을 불러오는 중 오류가 발생했습니다.');
  }
};

/**
 * 알림 읽음 처리
 */
export const markNotificationAsRead = async (notificationId: number): Promise<void> => {
  const token = await AsyncStorage.getItem('accessToken');
  
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  
  const url = `${API_BASE_URL}${API_ENDPOINTS.NOTIFICATION_READ(notificationId)}`;
  console.log(`[notificationApi] PATCH ${url}`);
  
  try {
    const response = await fetch(url, {
      method: 'PATCH',
      headers,
    });
    
    if (!response.ok) {
      let errorMessage = `HTTP ${response.status}: ${response.statusText}`;
      try {
        const errorText = await response.text();
        if (errorText) {
          try {
            const errorJson = JSON.parse(errorText);
            if (errorJson.message) {
              errorMessage = errorJson.message;
            }
          } catch {
            if (errorText.length < 200) {
              errorMessage = errorText;
            }
          }
        }
      } catch {
        // 에러 처리 실패
      }
      throw new Error(errorMessage);
    }
  } catch (error) {
    if (error instanceof Error) {
      throw error;
    }
    throw new Error('알림 읽음 처리 중 오류가 발생했습니다.');
  }
};

/**
 * 여러 알림 읽음 처리
 */
export const markAllNotificationsAsRead = async (notificationIds: number[]): Promise<void> => {
  const token = await AsyncStorage.getItem('accessToken');
  
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  
  const url = `${API_BASE_URL}${API_ENDPOINTS.NOTIFICATIONS_READ_ALL}`;
  console.log(`[notificationApi] PATCH ${url}`);
  
  try {
    const response = await fetch(url, {
      method: 'PATCH',
      headers,
      body: JSON.stringify(notificationIds),
    });
    
    if (!response.ok) {
      let errorMessage = `HTTP ${response.status}: ${response.statusText}`;
      try {
        const errorText = await response.text();
        if (errorText) {
          try {
            const errorJson = JSON.parse(errorText);
            if (errorJson.message) {
              errorMessage = errorJson.message;
            }
          } catch {
            if (errorText.length < 200) {
              errorMessage = errorText;
            }
          }
        }
      } catch {
        // 에러 처리 실패
      }
      throw new Error(errorMessage);
    }
  } catch (error) {
    if (error instanceof Error) {
      throw error;
    }
    throw new Error('알림 읽음 처리 중 오류가 발생했습니다.');
  }
};

/**
 * 유효기간 임박 알림 수동 트리거 (테스트용)
 * @param testMode 테스트 모드 (true: 만료 임박 기프티콘이 없어도 현재 사용자에게 테스트 알림 전송)
 */
export const triggerExpiryNotifications = async (testMode: boolean = false): Promise<string> => {
  const token = await AsyncStorage.getItem('accessToken');
  
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  };
  
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  
  const url = `${API_BASE_URL}${API_ENDPOINTS.NOTIFICATION_EXPIRY_TRIGGER}${testMode ? '?testMode=true' : ''}`;
  console.log(`[notificationApi] POST ${url}${testMode ? ' (testMode=true)' : ''}`);
  
  try {
    const response = await fetch(url, {
      method: 'POST',
      headers,
    });
    
    console.log(`[notificationApi] 응답 상태: ${response.status} ${response.statusText}`);
    
    if (!response.ok) {
      let errorMessage = `HTTP ${response.status}: ${response.statusText}`;
      try {
        const errorText = await response.text();
        if (errorText) {
          try {
            const errorJson = JSON.parse(errorText);
            if (errorJson.message) {
              errorMessage = errorJson.message;
            } else if (errorJson.status) {
              errorMessage = errorJson.status;
            }
            console.error('[notificationApi] 에러 응답:', errorJson);
          } catch {
            if (errorText.length < 200) {
              errorMessage = errorText;
            }
          }
        }
      } catch {
        // 에러 처리 실패
      }
      throw new Error(errorMessage);
    }
    
    const responseData: any = await response.json();
    console.log('[notificationApi] 응답 데이터:', JSON.stringify(responseData, null, 2));
    
    // 백엔드 ApiResponse 형식: { status: "SUCCESS", message: "...", data: "..." }
    if (responseData.status === 'SUCCESS' && responseData.message) {
      return responseData.message;
    } else if (responseData.message) {
      return responseData.message;
    } else {
      console.error('[notificationApi] 예상치 못한 응답 형식:', responseData);
      throw new Error('서버 응답 형식이 올바르지 않습니다.');
    }
  } catch (error) {
    if (error instanceof Error) {
      throw error;
    }
    throw new Error('유효기간 임박 알림 트리거 중 오류가 발생했습니다.');
  }
};
