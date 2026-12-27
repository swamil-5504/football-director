import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router'

import { Shell } from '@/layouts/Shell'
import { ClubPage } from '@/pages/Club'
import { Competitions } from '@/pages/Competitions'
import { Credits } from '@/pages/Credits'
import { DressingRoom } from '@/pages/DressingRoom'
import { Fixtures } from '@/pages/Fixtures'
import { Friends } from '@/pages/Friends'
import { Home } from '@/pages/Home'
import { Join } from '@/pages/Join'
import { NewCareer } from '@/pages/NewCareer'
import { Player } from '@/pages/Player'
import { Preview } from '@/pages/Preview'
import { Season } from '@/pages/Season'
import { Squad } from '@/pages/Squad'
import { Start } from '@/pages/Start'
import { Training } from '@/pages/Training'

const Tactics = lazy(() => import('@/pages/Tactics'))
const Live = lazy(() => import('@/pages/Live'))
const Report = lazy(() => import('@/pages/Report'))
const DataHub = lazy(() => import('@/pages/DataHub'))
const SetPieces = lazy(() => import('@/pages/SetPieces'))
const Scouting = lazy(() => import('@/pages/Scouting').then(m => ({ default: m.Scouting })))
const Transfers = lazy(() => import('@/pages/Transfers'))
const Finances = lazy(() => import('@/pages/Finances'))
const CareerPage = lazy(() => import('@/pages/Career'))
const Staff = lazy(() => import('@/pages/Staff'))
const Academy = lazy(() => import('@/pages/Academy'))
const Media = lazy(() => import('@/pages/Media'))
const Trophies = lazy(() => import('@/pages/Trophies'))
const wait = <p role="status" className="p-6 text-muted-foreground">Loading</p>

export function App() {
  return (
    <Suspense fallback={wait}>
      <Routes>
        <Route path="/" element={<Start />} />
        <Route path="/new" element={<NewCareer />} />
        <Route path="/friends" element={<NewCareer friends />} />
        <Route path="/join" element={<Join />} />
        <Route path="/career/:careerId" element={<Shell />}>
          <Route index element={<Home />} />
          <Route path="squad" element={<Squad />} />
          <Route path="tactics" element={<Tactics />} />
          <Route path="set-pieces" element={<SetPieces />} />
          <Route path="scouting" element={<Scouting />} />
          <Route path="transfers" element={<Transfers />} />
          <Route path="finances" element={<Finances />} />
          <Route path="manager" element={<CareerPage />} />
          <Route path="trophies" element={<Trophies />} />
          <Route path="staff" element={<Staff />} />
          <Route path="academy" element={<Academy />} />
          <Route path="press" element={<Media />} />
          <Route path="training" element={<Training />} />
          <Route path="dressing-room" element={<DressingRoom />} />
          <Route path="matches" element={<Fixtures />} />
          <Route path="live" element={<Live />} />
          <Route path="preview/:fixtureId" element={<Preview />} />
          <Route path="report/:fixtureId" element={<Report />} />
          <Route path="competitions/:competitionId?" element={<Competitions />} />
          <Route path="data" element={<DataHub />} />
          <Route path="club/:clubId" element={<ClubPage />} />
          <Route path="player/:playerId" element={<Player />} />
          <Route path="season" element={<Season />} />
          <Route path="friends" element={<Friends />} />
          <Route path="credits" element={<Credits />} />
        </Route>
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </Suspense>
  )
}
