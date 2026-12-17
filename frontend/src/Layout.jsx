import React from 'react';
import { useLocation } from 'react-router-dom';
import Navbar from './Navbar';

function Layout({ children }) {
  const location = useLocation();

  // Login and Register render a full-bleed scene of their own, so the
  // shared footer is hidden there — same authPaths approach Navbar uses
  // to hide itself on those routes.
  const authPaths = ['/login', '/register'];
  const showFooter = !authPaths.includes(location.pathname);

  return (
    <div style={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      <Navbar />
      {showFooter && localStorage.getItem('guest') && localStorage.getItem('token') && (
        <div role="status" style={styles.guestBanner}>
          You're trying Pit Stop with a guest garage. <a href="/register" style={{ fontWeight: 600 }}>Create a free account</a> to save it and share cars with family.
        </div>
      )}
      <main style={{
        flex: 1,
        maxWidth: '1200px',
        width: '100%',
        margin: '0 auto',
        padding: '30px 20px'
      }}>
        {children}
      </main>
      {showFooter && (
        <footer style={styles.footer}>
          <p>© 2026 Florida International University - PitStop Project</p>
        </footer>
      )}
    </div>
  );
}

const styles = {
  guestBanner: {
    textAlign: 'center',
    padding: '10px 16px',
    backgroundColor: '#fff4d6',
    color: '#5a4300',
    borderBottom: '1px solid #f0d58a',
    fontSize: '14px'
  },
  footer: {
    textAlign: 'center',
    padding: '20px',
    fontSize: '12px',
    color: '#666',
    backgroundColor: '#fff',
    borderTop: '1px solid #ddd',
    marginTop: '40px'
  }
};

export default Layout;