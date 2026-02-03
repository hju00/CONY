import React, { ReactNode } from 'react';
import { Dimensions } from 'react-native';
import styled from 'styled-components/native';
import Header from '../common/header/Header';
import Footer from '../common/footer/Footer';
import { COLORS } from '../../constants/colors';


const Container = styled.View`
  flex: 1;
  width: 100%;
  background-color: '#f5f5f5';
`;

const HeaderSection = styled.View`
  width: 100%;
  background-color: ${COLORS.white};
`;

const ContentSection = styled.ScrollView.attrs({
  contentContainerStyle: {
    paddingTop: '10%',
    paddingBottom: '5%',
  },
})`
  flex: 1;
`;


interface ContentLayoutProps {
  children: ReactNode;
  headerType?: 'default' | 'back';
  headerTitle?: ReactNode;
  onBack?: () => void;
  onNotificationClick?: () => void;
  onProfileClick?: () => void;
}

const ContentLayout = ({
  children,
  headerType = 'default',
  headerTitle,
  onBack,
  onNotificationClick,
  onProfileClick,
}: ContentLayoutProps) => {
  return (
    <Container>
      <HeaderSection>
        <Header
          type={headerType}
          title={headerTitle}
          onBack={onBack}
          onNotificationClick={onNotificationClick}
          onProfileClick={onProfileClick}
        />
      </HeaderSection>
      <ContentSection showsVerticalScrollIndicator={false}>
        {children}
      </ContentSection>
      <Footer />
    </Container>
  );
};

export default ContentLayout;
