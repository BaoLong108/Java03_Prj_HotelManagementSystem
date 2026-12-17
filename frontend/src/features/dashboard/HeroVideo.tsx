import { useEffect, useRef, useState } from 'react'
import film from '../../assets/hotel-stay.mp4'
import mobileFilm from '../../assets/hotel-stay-mobile.mp4'
import poster from '../../assets/hotel-stay.webp'
import './hero-video.css'

const motionPreference = () => globalThis.matchMedia?.('(prefers-reduced-motion: reduce)')

export function HeroVideo() {
  const ref = useRef<HTMLVideoElement>(null)
  const [source] = useState(() => globalThis.matchMedia?.('(max-width: 650px)').matches ? mobileFilm : film)
  const [reduced, setReduced] = useState(() => motionPreference()?.matches ?? false)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const media = motionPreference()
    const update = () => setReduced(!!media?.matches)
    media?.addEventListener('change', update)
    return () => media?.removeEventListener('change', update)
  }, [])

  useEffect(() => {
    const video = ref.current
    if (!video) return
    video.defaultMuted = true
    let inView = true
    const update = () => {
      if (document.hidden || !inView) {
        video.pause()
      } else if (video.paused) {
        video.play().catch(error => {
          if (error.name !== 'AbortError' && ref.current === video) setFailed(true)
        })
      }
    }
    const observer = window.IntersectionObserver && new IntersectionObserver(([entry]) => {
      inView = entry.isIntersecting
      update()
    })
    // WebKit may finish a loop seek paused, several frames into the next pass.
    const resumeLoop = () => {
      if (video.paused && video.currentTime < 1) update()
    }
    observer?.observe(video)
    video.addEventListener('seeked', resumeLoop)
    document.addEventListener('visibilitychange', update)
    return () => {
      observer?.disconnect()
      video.removeEventListener('seeked', resumeLoop)
      document.removeEventListener('visibilitychange', update)
    }
  }, [reduced, failed])

  return <>
    {reduced || failed
      ? <img className="hero-image" src={poster} alt="" fetchPriority="high" />
      : <video ref={ref} className="hero-image" src={source} poster={poster}
          autoPlay muted loop playsInline disablePictureInPicture aria-hidden="true"
          onError={() => setFailed(true)} />}
    <div className="hero-shade" />
  </>
}
