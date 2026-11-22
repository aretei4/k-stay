import { HashRouter, Routes, Route, Navigate, useLocation } from 'react-router-dom'
import { StoreProvider, useApp } from './store'
import DemoPanel from './components/DemoPanel'

import { Splash, SetupOwner, SetupHotel, SetupRooms, PinLock, Disabled } from './screens/Onboarding'
import Dashboard from './screens/Dashboard'
import Bookings from './screens/Bookings'
import CalendarScreen from './screens/CalendarScreen'
import More, { HotelProfile, RoomsSettings, SourcesSettings } from './screens/More'
import Reports from './screens/Reports'
import NewBooking from './screens/NewBooking'
import BookingDetail from './screens/BookingDetail'
import CheckIn from './screens/CheckIn'
import CheckOut from './screens/CheckOut'
import Bill from './screens/Bill'
import FlowMap from './screens/FlowMap'

function Toast() {
  const { toast } = useApp()
  if (!toast) return null
  return <div className="toast">{toast}</div>
}

/* Blocks the app tabs while the license is blocked. */
function Guard({ children }) {
  const { license } = useApp()
  const { pathname } = useLocation()
  if (license === 'blocked' && pathname !== '/disabled') return <Navigate to="/disabled" replace />
  return children
}

const AppRoutes = () => (
  <Routes>
    <Route path="/" element={<Navigate to="/splash" replace />} />
    <Route path="/splash" element={<Splash />} />
    <Route path="/lock" element={<PinLock />} />
    <Route path="/disabled" element={<Disabled />} />

    <Route path="/setup/owner" element={<SetupOwner />} />
    <Route path="/setup/hotel" element={<SetupHotel />} />
    <Route path="/setup/rooms" element={<SetupRooms />} />

    <Route path="/home" element={<Guard><Dashboard /></Guard>} />
    <Route path="/bookings" element={<Guard><Bookings /></Guard>} />
    <Route path="/calendar" element={<Guard><CalendarScreen /></Guard>} />
    <Route path="/more" element={<Guard><More /></Guard>} />

    <Route path="/settings/hotel" element={<Guard><HotelProfile /></Guard>} />
    <Route path="/settings/rooms" element={<Guard><RoomsSettings /></Guard>} />
    <Route path="/settings/sources" element={<Guard><SourcesSettings /></Guard>} />
    <Route path="/reports" element={<Guard><Reports /></Guard>} />

    <Route path="/new" element={<Guard><NewBooking /></Guard>} />
    <Route path="/booking/:id" element={<Guard><BookingDetail /></Guard>} />
    <Route path="/checkin/:id" element={<Guard><CheckIn /></Guard>} />
    <Route path="/checkout/:id" element={<Guard><CheckOut /></Guard>} />
    <Route path="/bill/:id" element={<Guard><Bill /></Guard>} />

    <Route path="*" element={<Navigate to="/home" replace />} />
  </Routes>
)

function Shell() {
  const { pathname } = useLocation()
  if (pathname === '/flow') return <FlowMap />
  return (
    <div className="stage">
      <DemoPanel />
      <div className="phone">
        <div className="phone-notch" />
        <AppRoutes />
        <Toast />
      </div>
    </div>
  )
}

export default function App() {
  return (
    <HashRouter>
      <StoreProvider>
        <Routes>
          <Route path="/flow" element={<FlowMap />} />
          <Route path="*" element={<Shell />} />
        </Routes>
      </StoreProvider>
    </HashRouter>
  )
}
