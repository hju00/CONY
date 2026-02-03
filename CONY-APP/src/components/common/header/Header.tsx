import React from 'react';
import { TouchableOpacity } from 'react-native';
import styled from 'styled-components/native';
import { useNavigation } from '@react-navigation/native';
import { COLORS } from '../../../constants/colors';
import { StyledText } from '../../../utils/StyledText';
import { Svg, Path, Circle, Line } from 'react-native-svg';

const Container = styled.View<{ $type: 'default' | 'main' | 'back'; $scrollTop: number }>`
  width: 100%;
  padding-vertical: 13px;
  padding-horizontal: 20px;
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  position: ${props => props.$type === 'back' ? 'relative' : 'absolute'};
  top: 0;
  left: 0;
  right: 0;
  z-index: 1000;
  background-color: ${props => {
    if (props.$type === 'back') {
      return COLORS.white;
    } 
    
    if (props.$type === 'default') {
      return '#f5f5f5' ;
    }

    // 스크롤에 따라 opacity 계산 (0 ~ 100px 스크롤 시 0 ~ 1)
    const opacity = Math.min(props.$scrollTop / 10, 1);

    return `rgba(245, 245, 245, ${opacity})`;
  }};
  
  border-bottom-width: ${props => props.$type === 'main' ? '0px' : '1px'} ;
  border-bottom-color: ${COLORS.background.lightGray} ;
`;

const IconContainer = styled.View`
  flex-direction: row;
  align-items: center;
  gap: 16px;
`;

const IconButton = styled.TouchableOpacity`
  padding: 4px;
  align-items: center;
  justify-content: center;
`;

const TitleContainer = styled.View`
  position: absolute;
  left: 0;
  right: 0;
  align-items: center;
  justify-content: center;
  padding-horizontal: 60px;
`;

const Spacer = styled.View`
  width: 24px;
`;

const BellIcon = ({ color }: { color: string }) => (
  <Svg width={24} height={24} viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth={2}>
    <Path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
    <Path d="M13.73 21a2 2 0 0 1-3.46 0" />
  </Svg>
);

const UserIcon = ({ color }: { color: string }) => (
  <Svg width={24} height={24} viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth={2}>
    <Path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
    <Circle cx="12" cy="7" r="4" />
  </Svg>
);

const BackIcon = ({ color }: { color: string }) => (
  <Svg width={24} height={24} viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth={2}>
    <Line x1="19" y1="12" x2="5" y2="12" />
    <Path d="M12 19l-7-7 7-7" />
  </Svg>
);

interface HeaderProps {
  type?: 'default' | 'main' | 'back';
  title?: React.ReactNode;
  onBack?: () => void;
  onNotificationClick?: () => void;
  onProfileClick?: () => void;
  isAtTop?: boolean;
  scrollTop?: number;
}

const Header = ({
  type = 'default',
  title,
  onBack,
  onNotificationClick,
  onProfileClick,
  isAtTop = false,
  scrollTop = 0,
}: HeaderProps) => {
  const navigation = useNavigation();

  const handleNotificationClick = () => {
    if (onNotificationClick) {
      onNotificationClick();
    } else {
      (navigation as any).navigate('AlertPage');
    }
  };

  const handleProfileClick = () => {
    if (onProfileClick) {
      onProfileClick();
    } else {
      (navigation as any).navigate('Mypage');
    }
  };

  const handleBackPress = () => {
    if (onBack) {
      onBack();
    } else {
      if ((navigation as any).canGoBack()) {
        (navigation as any).goBack();
      }
    }
  };

  // 스크롤에 따라 텍스트 및 아이콘 색상 계산
  const iconColor = scrollTop > 50 ? COLORS.text.primary : COLORS.white;

  if (type === 'back') {
    return (
      <Container $type={type} $scrollTop={scrollTop}>
        <IconButton onPress={handleBackPress}>
          <BackIcon color={COLORS.text.primary} />
        </IconButton>
        {title && (
          <TitleContainer>
            {typeof title === 'string' ? (
              <StyledText fontSize={18} fontWeight={600} color={COLORS.text.primary}>
                {title}
              </StyledText>
            ) : (
              title
            )}
          </TitleContainer>
        )}
        <Spacer />
      </Container>
    );
  }

  const handleLogoPress = () => {
    (navigation as any).navigate('MainPage');
  };

  // 스크롤에 따라 텍스트 색상 계산
  const textColor = scrollTop > 50 ? COLORS.text.primary : COLORS.white;

  
  if (type === 'default') {
    return (
      <Container $type="default" $scrollTop={0}>
      <TouchableOpacity onPress={handleLogoPress}>
        <StyledText fontSize={20} fontWeight={900} color={COLORS.text.primary}>
          CONY
        </StyledText>
      </TouchableOpacity>
      <IconContainer>
        <IconButton onPress={handleNotificationClick}>
          <BellIcon color={COLORS.text.primary} />
        </IconButton>
        <IconButton onPress={handleProfileClick}>
          <UserIcon color={COLORS.text.primary} />
        </IconButton>
      </IconContainer>
    </Container>
    );
  }


  return (
    <Container $type={type} $scrollTop={scrollTop}>
      <TouchableOpacity onPress={handleLogoPress}>
        <StyledText fontSize={20} fontWeight={900} color={textColor}>
          CONY
        </StyledText>
      </TouchableOpacity>
      <IconContainer>
        <IconButton onPress={handleNotificationClick}>
          <BellIcon color={iconColor} />
        </IconButton>
        <IconButton onPress={handleProfileClick}>
          <UserIcon color={iconColor} />
        </IconButton>
      </IconContainer>
    </Container>
  );
};

export default Header;
