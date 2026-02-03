import React, { ReactNode, useState } from 'react';
import styled from 'styled-components/native';
import Header from '@/components/common/header/Header';
import Footer from '@/components/common/footer/Footer';
import { COLORS } from '@/constants/colors';

const Container = styled.View`
  flex: 1;
`;


const ContentSection = styled.ScrollView.attrs({
  contentContainerStyle: {
    paddingBottom: '5%',
  },
})`
  flex: 1;
`;



interface MainLayoutProps {
  children: ReactNode;
  headerType?: 'default' | 'main' | 'back';
  headerTitle?: ReactNode;
  onBack?: () => void;
  onNotificationClick?: () => void;
  onProfileClick?: () => void;
  onScroll?: (scrollTop: number) => void;
  isAtTop?: boolean;
}

const MainLayout = ({
  children,
  headerType = 'main',
  headerTitle,
  onBack,
  onNotificationClick,
  onProfileClick,
  onScroll,
  isAtTop = false,
}: MainLayoutProps) => {
  const [scrollTop, setScrollTop] = useState(0);

  const handleScroll = (event: any) => {
    const newScrollTop = event.nativeEvent.contentOffset.y;
    setScrollTop(newScrollTop);
    onScroll?.(newScrollTop);
  };

  return (
    <Container>
      <Header
        type={headerType}
        title={headerTitle}
        onBack={onBack}
        onNotificationClick={onNotificationClick}
        onProfileClick={onProfileClick}
        isAtTop={isAtTop}
        scrollTop={scrollTop}
      />
      <ContentSection
        showsVerticalScrollIndicator={false}
        onScroll={handleScroll}
        scrollEventThrottle={16}
      >
        {children}
      </ContentSection>
        <Footer />
    </Container>
  );
};

export default MainLayout;
